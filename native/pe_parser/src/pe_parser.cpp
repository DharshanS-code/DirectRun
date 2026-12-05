#include "directrun/pe_parser.h"

#include <algorithm>
#include <cstdio>
#include <cstring>

namespace directrun {
namespace {

constexpr uint16_t kDosMagic = 0x5A4D;         // "MZ"
constexpr uint32_t kPeSignature = 0x00004550;  // "PE\0\0"
constexpr uint32_t kOptMagicPe32 = 0x10B;
constexpr uint32_t kOptMagicPe32Plus = 0x20B;
constexpr size_t kMaxSections = 96;  // Windows loader limit.
constexpr size_t kMaxImportDescriptors = 4096;
constexpr size_t kMaxFunctionsPerDll = 4096;
constexpr size_t kMaxTotalFunctions = 32768;
constexpr size_t kMaxDllName = 256;
constexpr size_t kMaxFunctionName = 512;

struct Section {
  PeSection reported;
  uint32_t rawPointer = 0;
  bool rawValid = false;
};

bool readU16(const ByteReader& reader, uint64_t offset, uint16_t* out) {
  uint8_t bytes[2];
  if (!reader.read(offset, bytes, sizeof bytes)) return false;
  *out = static_cast<uint16_t>(bytes[0] | (bytes[1] << 8));
  return true;
}

bool readU32(const ByteReader& reader, uint64_t offset, uint32_t* out) {
  uint8_t bytes[4];
  if (!reader.read(offset, bytes, sizeof bytes)) return false;
  *out = static_cast<uint32_t>(bytes[0]) | (static_cast<uint32_t>(bytes[1]) << 8) |
         (static_cast<uint32_t>(bytes[2]) << 16) | (static_cast<uint32_t>(bytes[3]) << 24);
  return true;
}

bool readU64(const ByteReader& reader, uint64_t offset, uint64_t* out) {
  uint32_t low = 0;
  uint32_t high = 0;
  if (!readU32(reader, offset, &low) || !readU32(reader, offset + 4, &high)) return false;
  *out = static_cast<uint64_t>(low) | (static_cast<uint64_t>(high) << 32);
  return true;
}

// Reads a NUL-terminated printable string. The output is sanitized to ASCII so
// arbitrary bytes from an untrusted executable cannot corrupt the JSON report.
std::string readAsciiZ(const ByteReader& reader, uint64_t offset, size_t maxLength,
                       bool* terminated) {
  *terminated = false;
  std::string result;
  const uint64_t fileSize = reader.size();
  for (size_t i = 0; i < maxLength && offset + i < fileSize; ++i) {
    uint8_t byte = 0;
    if (!reader.read(offset + i, &byte, 1)) return result;
    if (byte == 0) {
      *terminated = true;
      return result;
    }
    result.push_back(byte >= 0x20 && byte < 0x7F ? static_cast<char>(byte) : '?');
  }
  return result;
}

std::string architectureName(uint16_t machine) {
  switch (machine) {
    case 0x014C:
      return "x86";
    case 0x8664:
      return "x86-64";
    case 0xAA64:
      return "ARM64";
    default: {
      char buffer[32];
      std::snprintf(buffer, sizeof buffer, "Unknown (0x%04X)", machine);
      return buffer;
    }
  }
}

std::string subsystemName(uint16_t subsystem) {
  switch (subsystem) {
    case 1:
      return "Native";
    case 2:
      return "Windows GUI";
    case 3:
      return "Windows Console";
    case 5:
      return "OS/2 Console";
    case 7:
      return "POSIX Console";
    case 9:
      return "Windows CE GUI";
    case 10:
      return "EFI Application";
    case 11:
      return "EFI Boot Driver";
    case 12:
      return "EFI Runtime Driver";
    case 13:
      return "EFI ROM";
    case 14:
      return "Xbox";
    case 16:
      return "Windows Boot Application";
    default: {
      char buffer[32];
      std::snprintf(buffer, sizeof buffer, "Unknown (%u)", subsystem);
      return buffer;
    }
  }
}

// Maps a PE relative virtual address to a file offset using section metadata.
// Returns false for addresses that have no file-backed bytes.
bool rvaToOffset(const std::vector<Section>& sections, uint32_t sizeOfHeaders,
                 uint64_t fileSize, uint32_t rva, uint64_t* out) {
  if (rva < sizeOfHeaders) {
    if (rva < fileSize) {
      *out = rva;
      return true;
    }
    return false;
  }
  for (const Section& section : sections) {
    if (!section.rawValid) continue;
    const uint64_t virtualAddress = section.reported.virtualAddress;
    const uint64_t span = std::max<uint64_t>(section.reported.virtualSize,
                                             section.reported.rawSize);
    if (span == 0 || rva < virtualAddress || static_cast<uint64_t>(rva) >= virtualAddress + span) {
      continue;
    }
    const uint64_t delta = static_cast<uint64_t>(rva) - virtualAddress;
    if (delta >= section.reported.rawSize) return false;  // Virtual-only page.
    const uint64_t offset = static_cast<uint64_t>(section.rawPointer) + delta;
    if (offset >= fileSize) return false;
    *out = offset;
    return true;
  }
  return false;
}

void parseImports(const ByteReader& reader, const std::vector<Section>& sections,
                  uint32_t sizeOfHeaders, uint32_t importRva, bool pe32, PeAnalysis* result) {
  uint64_t descriptorOffset = 0;
  if (!rvaToOffset(sections, sizeOfHeaders, reader.size(), importRva, &descriptorOffset)) {
    result->warnings.push_back("Import directory RVA does not map to file data.");
    return;
  }

  const size_t thunkSize = pe32 ? 4 : 8;
  const uint64_t ordinalFlag = pe32 ? 0x80000000ULL : 0x8000000000000000ULL;
  size_t totalFunctions = 0;
  bool warnedTruncated = false;

  for (size_t index = 0; index < kMaxImportDescriptors; ++index) {
    const uint64_t descriptor = descriptorOffset + index * 20;
    uint32_t originalFirstThunk = 0;
    uint32_t timestamp = 0;
    uint32_t forwarderChain = 0;
    uint32_t nameRva = 0;
    uint32_t firstThunk = 0;
    if (!readU32(reader, descriptor + 0, &originalFirstThunk) ||
        !readU32(reader, descriptor + 4, &timestamp) ||
        !readU32(reader, descriptor + 8, &forwarderChain) ||
        !readU32(reader, descriptor + 12, &nameRva) ||
        !readU32(reader, descriptor + 16, &firstThunk)) {
      result->warnings.push_back("Import table is truncated.");
      return;
    }
    if (originalFirstThunk == 0 && timestamp == 0 && forwarderChain == 0 && nameRva == 0 &&
        firstThunk == 0) {
      return;  // Null descriptor terminates the table.
    }
    if (nameRva == 0) {
      result->warnings.push_back("Import descriptor has no DLL name.");
      return;
    }

    uint64_t nameOffset = 0;
    if (!rvaToOffset(sections, sizeOfHeaders, reader.size(), nameRva, &nameOffset)) {
      result->warnings.push_back("Import DLL name RVA does not map to file data.");
      return;
    }
    bool terminated = false;
    std::string dllName = readAsciiZ(reader, nameOffset, kMaxDllName, &terminated);
    if (!terminated || dllName.empty()) {
      result->warnings.push_back("Import DLL name is unreadable.");
      return;
    }

    PeImport import;
    import.dll = dllName;

    const uint32_t thunkRva = originalFirstThunk != 0 ? originalFirstThunk : firstThunk;
    uint64_t thunkOffset = 0;
    if (thunkRva != 0 &&
        !rvaToOffset(sections, sizeOfHeaders, reader.size(), thunkRva, &thunkOffset)) {
      import.truncated = true;
      result->warnings.push_back("Import thunk table for " + dllName +
                                 " does not map to file data.");
    }

    if (thunkRva != 0 && thunkOffset != 0) {
      for (size_t i = 0; i < kMaxFunctionsPerDll; ++i) {
        uint64_t entry = 0;
        if (pe32) {
          uint32_t value = 0;
          if (!readU32(reader, thunkOffset + i * thunkSize, &value)) {
            import.truncated = true;
            break;
          }
          entry = value;
        } else if (!readU64(reader, thunkOffset + i * thunkSize, &entry)) {
          import.truncated = true;
          break;
        }
        if (entry == 0) break;

        if ((entry & ordinalFlag) != 0) {
          char ordinal[32];
          std::snprintf(ordinal, sizeof ordinal, "Ordinal %u",
                        static_cast<unsigned>(entry & 0xFFFF));
          import.functions.emplace_back(ordinal);
        } else {
          uint64_t functionOffset = 0;
          if (!rvaToOffset(sections, sizeOfHeaders, reader.size(),
                           static_cast<uint32_t>(entry & 0x7FFFFFFFULL), &functionOffset)) {
            import.truncated = true;
            break;
          }
          bool functionTerminated = false;
          // Skip the 2-byte hint that precedes each IMAGE_IMPORT_BY_NAME string.
          std::string function = readAsciiZ(reader, functionOffset + 2, kMaxFunctionName,
                                            &functionTerminated);
          if (!functionTerminated || function.empty()) {
            import.truncated = true;
            break;
          }
          import.functions.push_back(std::move(function));
        }

        if (++totalFunctions >= kMaxTotalFunctions) {
          import.truncated = true;
          result->warnings.push_back("Import analysis stopped after " +
                                     std::to_string(kMaxTotalFunctions) + " symbols.");
          result->imports.push_back(std::move(import));
          return;
        }
      }
      if (import.functions.size() >= kMaxFunctionsPerDll) import.truncated = true;
    }

    if (import.truncated && !warnedTruncated) {
      warnedTruncated = true;
      result->warnings.push_back("Some import entries could not be read completely.");
    }
    result->imports.push_back(std::move(import));
  }

  result->warnings.push_back("Import table is too large; analysis stopped after " +
                             std::to_string(kMaxImportDescriptors) + " descriptors.");
}

}  // namespace

bool MemoryReader::read(uint64_t offset, void* dst, size_t length) const {
  if (offset > size_) return false;
  if (length > size_ - offset) return false;
  if (length == 0) return true;
  std::memcpy(dst, data_ + offset, length);
  return true;
}

PeAnalysis analyze(const ByteReader& reader) {
  PeAnalysis result;
  result.fileSize = reader.size();

  if (reader.size() < 0x40) {
    result.error = "File is too small to be a PE executable.";
    return result;
  }

  uint16_t dosMagic = 0;
  if (!readU16(reader, 0x00, &dosMagic) || dosMagic != kDosMagic) {
    result.error = "Not a PE file: missing MZ signature.";
    return result;
  }

  uint32_t peOffset = 0;
  if (!readU32(reader, 0x3C, &peOffset)) {
    result.error = "DOS header is truncated.";
    return result;
  }
  if (peOffset < 0x40 || static_cast<uint64_t>(peOffset) + 24 > reader.size()) {
    result.error = "Invalid DOS header: PE header offset is out of range.";
    return result;
  }

  uint32_t signature = 0;
  if (!readU32(reader, peOffset, &signature) || signature != kPeSignature) {
    result.error = "Not a PE file: missing PE signature.";
    return result;
  }

  uint16_t machine = 0;
  uint16_t numberOfSections = 0;
  uint16_t sizeOfOptionalHeader = 0;
  uint16_t characteristics = 0;
  const uint64_t coffOffset = static_cast<uint64_t>(peOffset) + 4;
  if (!readU16(reader, coffOffset + 0, &machine) ||
      !readU16(reader, coffOffset + 2, &numberOfSections) ||
      !readU16(reader, coffOffset + 16, &sizeOfOptionalHeader) ||
      !readU16(reader, coffOffset + 18, &characteristics)) {
    result.error = "COFF header is truncated.";
    return result;
  }

  if (numberOfSections == 0) {
    result.error = "PE has no sections.";
    return result;
  }
  if (numberOfSections > kMaxSections) {
    result.error = "Section count exceeds the Windows loader limit (96).";
    return result;
  }

  const uint64_t optionalOffset = coffOffset + 20;
  if (sizeOfOptionalHeader < 2 ||
      optionalOffset + sizeOfOptionalHeader > reader.size()) {
    result.error = "Optional header is missing or truncated.";
    return result;
  }

  uint16_t optionalMagic = 0;
  if (!readU16(reader, optionalOffset, &optionalMagic)) {
    result.error = "Optional header is truncated.";
    return result;
  }
  bool pe32 = false;
  if (optionalMagic == kOptMagicPe32) {
    pe32 = true;
  } else if (optionalMagic == kOptMagicPe32Plus) {
    pe32 = false;
  } else {
    char buffer[64];
    std::snprintf(buffer, sizeof buffer, "Unsupported optional header magic 0x%04X.",
                  optionalMagic);
    result.error = buffer;
    return result;
  }

  const size_t minimumOptionalSize = pe32 ? 96 : 112;
  if (sizeOfOptionalHeader < minimumOptionalSize) {
    result.error = "Optional header is too small for the declared PE format.";
    return result;
  }

  uint64_t imageBase = 0;
  if (pe32) {
    uint32_t base = 0;
    if (!readU32(reader, optionalOffset + 28, &base)) {
      result.error = "Optional header is truncated.";
      return result;
    }
    imageBase = base;
  } else if (!readU64(reader, optionalOffset + 24, &imageBase)) {
    result.error = "Optional header is truncated.";
    return result;
  }

  uint32_t sizeOfHeaders = 0;
  uint16_t subsystem = 0;
  if (!readU32(reader, optionalOffset + 60, &sizeOfHeaders) ||
      !readU16(reader, optionalOffset + 68, &subsystem)) {
    result.error = "Optional header is truncated.";
    return result;
  }

  uint32_t numberOfRvaAndSizes = 0;
  const uint64_t directoryCountOffset = optionalOffset + (pe32 ? 92 : 108);
  const uint64_t directoryStart = optionalOffset + (pe32 ? 96 : 112);
  if (!readU32(reader, directoryCountOffset, &numberOfRvaAndSizes)) {
    result.error = "Optional header is truncated.";
    return result;
  }

  uint32_t importRva = 0;
  uint32_t importSize = 0;
  if (numberOfRvaAndSizes >= 2 && directoryStart + 16 <= optionalOffset + sizeOfOptionalHeader) {
    // Data directory index 1 is the import table; each entry is 8 bytes.
    if (!readU32(reader, directoryStart + 8, &importRva) ||
        !readU32(reader, directoryStart + 12, &importSize)) {
      result.error = "Optional header data directories are truncated.";
      return result;
    }
  }

  const uint64_t sectionTableOffset = optionalOffset + sizeOfOptionalHeader;
  if (sectionTableOffset + static_cast<uint64_t>(numberOfSections) * 40 > reader.size()) {
    result.error = "Section table is truncated.";
    return result;
  }

  std::vector<Section> sections;
  sections.reserve(numberOfSections);
  for (size_t i = 0; i < numberOfSections; ++i) {
    const uint64_t header = sectionTableOffset + i * 40;
    uint8_t rawName[8] = {};
    if (!reader.read(header, rawName, sizeof rawName)) {
      result.error = "Section table is truncated.";
      return result;
    }
    Section section;
    size_t nameLength = 0;
    while (nameLength < sizeof rawName && rawName[nameLength] != 0) ++nameLength;
    for (size_t j = 0; j < nameLength; ++j) {
      const uint8_t byte = rawName[j];
      section.reported.name.push_back(byte >= 0x20 && byte < 0x7F ? static_cast<char>(byte) : '?');
    }
    uint32_t rawSize = 0;
    uint32_t rawPointer = 0;
    if (!readU32(reader, header + 8, &section.reported.virtualSize) ||
        !readU32(reader, header + 12, &section.reported.virtualAddress) ||
        !readU32(reader, header + 16, &rawSize) ||
        !readU32(reader, header + 20, &rawPointer)) {
      result.error = "Section table is truncated.";
      return result;
    }
    section.reported.rawSize = rawSize;
    section.rawPointer = rawPointer;
    section.rawValid = rawSize == 0 ||
                       static_cast<uint64_t>(rawPointer) + rawSize <= reader.size();
    if (rawSize != 0 && !section.rawValid) {
      result.warnings.push_back("Section '" + section.reported.name +
                                "' points outside the file.");
    }
    sections.push_back(std::move(section));
  }

  result.ok = true;
  result.format = pe32 ? "PE32" : "PE32+";
  result.machine = machine;
  result.architecture = architectureName(machine);
  result.subsystem = subsystem;
  result.subsystemName = subsystemName(subsystem);
  result.imageBase = imageBase;
  result.sectionCount = numberOfSections;
  result.characteristics = characteristics;
  for (const Section& section : sections) {
    result.sections.push_back(section.reported);
  }

  if (importRva != 0 && importSize != 0) {
    parseImports(reader, sections, sizeOfHeaders, importRva, pe32, &result);
  }

  return result;
}

}  // namespace directrun
