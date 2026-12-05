#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "directrun/pe_parser.h"

namespace {

int g_checks = 0;
int g_failures = 0;

#define CHECK(condition)                                                            \
  do {                                                                              \
    ++g_checks;                                                                     \
    if (!(condition)) {                                                             \
      ++g_failures;                                                                 \
      std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #condition);      \
    }                                                                               \
  } while (0)

using Bytes = std::vector<uint8_t>;

void put16(Bytes& bytes, size_t offset, uint16_t value) {
  bytes[offset + 0] = static_cast<uint8_t>(value & 0xFF);
  bytes[offset + 1] = static_cast<uint8_t>((value >> 8) & 0xFF);
}

void put32(Bytes& bytes, size_t offset, uint32_t value) {
  for (int i = 0; i < 4; ++i) {
    bytes[offset + i] = static_cast<uint8_t>((value >> (8 * i)) & 0xFF);
  }
}

void put64(Bytes& bytes, size_t offset, uint64_t value) {
  for (int i = 0; i < 8; ++i) {
    bytes[offset + i] = static_cast<uint8_t>((value >> (8 * i)) & 0xFF);
  }
}

void putAsciiZ(Bytes& bytes, size_t offset, const char* text) {
  const size_t length = std::strlen(text);
  std::memcpy(bytes.data() + offset, text, length);
  bytes[offset + length] = 0;
}

void putImportName(Bytes& bytes, size_t offset, const char* text) {
  bytes[offset + 0] = 0;  // Hint.
  bytes[offset + 1] = 0;
  putAsciiZ(bytes, offset + 2, text);
}

// Builds a minimal but structurally valid PE image with one .idata section and
// one import descriptor (KERNEL32.dll, two named imports). Everything is
// generated here, so the repository carries no third-party executable binaries.
Bytes buildPe(bool pe32, uint16_t machine, uint16_t subsystem) {
  const size_t peOffset = 0x80;
  const size_t optionalSize = pe32 ? 0xE0 : 0xF0;
  const size_t sectionOffset = peOffset + 24 + optionalSize;
  Bytes bytes(0x400, 0);

  put16(bytes, 0x00, 0x5A4D);  // MZ
  put32(bytes, 0x3C, static_cast<uint32_t>(peOffset));
  put32(bytes, peOffset, 0x00004550);  // PE\0\0
  put16(bytes, peOffset + 4, machine);
  put16(bytes, peOffset + 6, 1);  // NumberOfSections
  put16(bytes, peOffset + 20, static_cast<uint16_t>(optionalSize));
  put16(bytes, peOffset + 22, 0x0022);  // Executable image | large address aware.

  const size_t optional = peOffset + 24;
  put16(bytes, optional, pe32 ? 0x10B : 0x20B);
  if (pe32) {
    put32(bytes, optional + 28, 0x00400000);
  } else {
    put64(bytes, optional + 24, 0x0000000140000000ULL);
  }
  put32(bytes, optional + 56, 0x2000);  // SizeOfImage
  put32(bytes, optional + 60, 0x200);   // SizeOfHeaders
  put16(bytes, optional + 68, subsystem);
  put32(bytes, optional + (pe32 ? 92 : 108), 16);  // NumberOfRvaAndSizes

  const size_t directories = optional + (pe32 ? 96 : 112);
  put32(bytes, directories + 8, 0x1000);  // Import directory RVA
  put32(bytes, directories + 12, 0x28);   // Import directory size

  std::memcpy(bytes.data() + sectionOffset, ".idata", 6);
  put32(bytes, sectionOffset + 8, 0x200);  // VirtualSize
  put32(bytes, sectionOffset + 12, 0x1000);  // VirtualAddress
  put32(bytes, sectionOffset + 16, 0x200);   // SizeOfRawData
  put32(bytes, sectionOffset + 20, 0x200);   // PointerToRawData
  put32(bytes, sectionOffset + 36, 0x40000040);  // Initialized data | readable

  // One import descriptor followed by the null terminator at RVA 0x1000.
  const size_t descriptor = 0x200;
  put32(bytes, descriptor + 0, 0x1040);   // OriginalFirstThunk
  put32(bytes, descriptor + 12, 0x1060);  // Name RVA
  put32(bytes, descriptor + 16, 0x1050);  // FirstThunk

  if (pe32) {
    put32(bytes, 0x240, 0x1070);
    put32(bytes, 0x244, 0x1080);
  } else {
    put64(bytes, 0x240, 0x1070);
    put64(bytes, 0x248, 0x1080);
  }

  putAsciiZ(bytes, 0x260, "KERNEL32.dll");
  putImportName(bytes, 0x270, "ExitProcess");
  putImportName(bytes, 0x280, "WriteFile");
  return bytes;
}

directrun::PeAnalysis analyzeBytes(const Bytes& bytes) {
  return directrun::analyze(directrun::MemoryReader(bytes.data(), bytes.size()));
}

void testValidPe32X86() {
  const Bytes bytes = buildPe(true, 0x014C, 2);
  const directrun::PeAnalysis result = analyzeBytes(bytes);

  CHECK(result.ok);
  CHECK(result.error.empty());
  CHECK(result.format == "PE32");
  CHECK(result.architecture == "x86");
  CHECK(result.machine == 0x014C);
  CHECK(result.subsystem == 2);
  CHECK(result.subsystemName == "Windows GUI");
  CHECK(result.imageBase == 0x00400000);
  CHECK(result.sectionCount == 1);
  CHECK(result.characteristics == 0x0022);
  CHECK(result.fileSize == bytes.size());
  CHECK(result.sections.size() == 1);
  CHECK(result.sections[0].name == ".idata");
  CHECK(result.sections[0].virtualAddress == 0x1000);
  CHECK(result.sections[0].virtualSize == 0x200);
  CHECK(result.sections[0].rawSize == 0x200);
  CHECK(result.imports.size() == 1);
  CHECK(result.imports[0].dll == "KERNEL32.dll");
  CHECK(result.imports[0].functions.size() == 2);
  CHECK(result.imports[0].functions[0] == "ExitProcess");
  CHECK(result.imports[0].functions[1] == "WriteFile");
  CHECK(!result.imports[0].truncated);
  CHECK(result.warnings.empty());
}

void testValidPe32PlusArm64() {
  const Bytes bytes = buildPe(false, 0xAA64, 3);
  const directrun::PeAnalysis result = analyzeBytes(bytes);

  CHECK(result.ok);
  CHECK(result.format == "PE32+");
  CHECK(result.architecture == "ARM64");
  CHECK(result.subsystem == 3);
  CHECK(result.subsystemName == "Windows Console");
  CHECK(result.imageBase == 0x0000000140000000ULL);
  CHECK(result.imports.size() == 1);
  CHECK(result.imports[0].dll == "KERNEL32.dll");
  CHECK(result.imports[0].functions.size() == 2);
  CHECK(result.imports[0].functions[0] == "ExitProcess");
  CHECK(result.imports[0].functions[1] == "WriteFile");
}

void testValidPe32PlusX64() {
  const Bytes bytes = buildPe(false, 0x8664, 2);
  const directrun::PeAnalysis result = analyzeBytes(bytes);

  CHECK(result.ok);
  CHECK(result.format == "PE32+");
  CHECK(result.architecture == "x86-64");
}

void testRejectsNonPe() {
  Bytes bytes(0x100, 0);
  directrun::PeAnalysis result = analyzeBytes(bytes);
  CHECK(!result.ok);
  CHECK(result.error.find("MZ") != std::string::npos);

  result = directrun::analyze(directrun::MemoryReader(nullptr, 0));
  CHECK(!result.ok);
  CHECK(!result.error.empty());
}

void testRejectsBadOffsetsAndSignatures() {
  Bytes bytes = buildPe(true, 0x014C, 2);

  Bytes badDosOffset = bytes;
  put32(badDosOffset, 0x3C, 0xFFFFFF00);
  CHECK(!analyzeBytes(badDosOffset).ok);

  Bytes badSignature = bytes;
  put32(badSignature, 0x80, 0x00000000);
  CHECK(!analyzeBytes(badSignature).ok);

  Bytes badOptionalMagic = bytes;
  put16(badOptionalMagic, 0x80 + 24, 0x0999);
  CHECK(!analyzeBytes(badOptionalMagic).ok);

  Bytes hugeSectionCount = bytes;
  put16(hugeSectionCount, 0x80 + 6, 500);
  CHECK(!analyzeBytes(hugeSectionCount).ok);

  Bytes zeroSections = bytes;
  put16(zeroSections, 0x80 + 6, 0);
  CHECK(!analyzeBytes(zeroSections).ok);

  Bytes tinyOptionalHeader = bytes;
  put16(tinyOptionalHeader, 0x80 + 20, 4);
  CHECK(!analyzeBytes(tinyOptionalHeader).ok);
}

void testTruncatedFilesFailSafely() {
  const Bytes bytes = buildPe(true, 0x014C, 2);
  for (size_t length = 0; length <= bytes.size(); length += 7) {
    const directrun::PeAnalysis result =
        directrun::analyze(directrun::MemoryReader(bytes.data(), length));
    if (!result.ok) {
      CHECK(!result.error.empty());
    }
  }
}

void testUnmappedImportsBecomeWarnings() {
  Bytes bytes = buildPe(true, 0x014C, 2);
  const size_t directories = 0x80 + 24 + 96;
  put32(bytes, directories + 8, 0x00900000);  // Not covered by any section.

  const directrun::PeAnalysis result = analyzeBytes(bytes);
  CHECK(result.ok);
  CHECK(result.imports.empty());
  CHECK(!result.warnings.empty());
}

void testOrdinalAndTruncatedImports() {
  Bytes bytes = buildPe(true, 0x014C, 2);
  put32(bytes, 0x240, 0x8000002A);  // Ordinal 42.
  put32(bytes, 0x244, 0);           // End of thunk list.

  directrun::PeAnalysis result = analyzeBytes(bytes);
  CHECK(result.ok);
  CHECK(result.imports.size() == 1);
  CHECK(result.imports[0].functions.size() == 1);
  CHECK(result.imports[0].functions[0] == "Ordinal 42");

  Bytes brokenThunks = buildPe(true, 0x014C, 2);
  put32(brokenThunks, 0x200 + 0, 0x00900000);  // OriginalFirstThunk outside sections.
  result = analyzeBytes(brokenThunks);
  CHECK(result.ok);
  CHECK(result.imports.size() == 1);
  CHECK(result.imports[0].truncated);
  CHECK(!result.warnings.empty());
}

void testFuzzMutationsDoNotCrash() {
  const Bytes seed = buildPe(true, 0x014C, 2);
  uint32_t state = 0x1234567u;
  const auto nextRandom = [&state]() {
    state ^= state << 13;
    state ^= state >> 17;
    state ^= state << 5;
    return state;
  };

  for (int iteration = 0; iteration < 3000; ++iteration) {
    Bytes mutated = seed;
    const int flips = 1 + static_cast<int>(nextRandom() % 8);
    for (int flip = 0; flip < flips; ++flip) {
      mutated[nextRandom() % mutated.size()] ^=
          static_cast<uint8_t>(1u << (nextRandom() % 8));
    }
    const directrun::PeAnalysis result = analyzeBytes(mutated);
    if (!result.ok) {
      CHECK(!result.error.empty());
    }
  }
}

void testMemoryReaderBounds() {
  const uint8_t data[4] = {1, 2, 3, 4};
  const directrun::MemoryReader reader(data, sizeof data);
  uint8_t out[5] = {};
  CHECK(reader.read(0, out, 4));
  CHECK(out[0] == 1 && out[3] == 4);
  CHECK(!reader.read(0, out, 5));
  CHECK(!reader.read(1, out, 4));
  CHECK(!reader.read(5, out, 0));
  CHECK(reader.read(4, out, 0));
}

}  // namespace

int main() {
  testValidPe32X86();
  testValidPe32PlusArm64();
  testValidPe32PlusX64();
  testRejectsNonPe();
  testRejectsBadOffsetsAndSignatures();
  testTruncatedFilesFailSafely();
  testUnmappedImportsBecomeWarnings();
  testOrdinalAndTruncatedImports();
  testFuzzMutationsDoNotCrash();
  testMemoryReaderBounds();

  if (g_failures == 0) {
    std::printf("OK: %d checks passed\n", g_checks);
    return 0;
  }
  std::fprintf(stderr, "FAILED: %d of %d checks failed\n", g_failures, g_checks);
  return 1;
}
