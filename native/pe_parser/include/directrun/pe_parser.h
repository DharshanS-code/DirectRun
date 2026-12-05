#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace directrun {

// Read-only, bounds-checked view over an executable. Implementations may back
// this with Android file descriptors or in-memory test fixtures.
class ByteReader {
 public:
  virtual ~ByteReader() = default;
  virtual uint64_t size() const = 0;
  virtual bool read(uint64_t offset, void* dst, size_t length) const = 0;
};

class MemoryReader final : public ByteReader {
 public:
  MemoryReader(const uint8_t* data, size_t size) : data_(data), size_(size) {}
  uint64_t size() const override { return size_; }
  bool read(uint64_t offset, void* dst, size_t length) const override;

 private:
  const uint8_t* data_;
  size_t size_;
};

struct PeSection {
  std::string name;
  uint32_t virtualAddress = 0;
  uint32_t virtualSize = 0;
  uint32_t rawSize = 0;
};

struct PeImport {
  std::string dll;
  std::vector<std::string> functions;
  bool truncated = false;
};

struct PeAnalysis {
  bool ok = false;
  std::string error;
  uint64_t fileSize = 0;
  std::string format;        // "PE32" or "PE32+"
  uint16_t machine = 0;
  std::string architecture;  // "x86", "x86-64", "ARM64", or "Unknown (0x....)"
  uint16_t subsystem = 0;
  std::string subsystemName;
  uint64_t imageBase = 0;
  uint16_t sectionCount = 0;
  uint16_t characteristics = 0;
  std::vector<PeSection> sections;
  std::vector<PeImport> imports;
  std::vector<std::string> warnings;
};

// Parses headers and the static import table. Never maps or executes the file.
// Malformed input returns ok == false with a human-readable error; recoverable
// problems (for example a bad import directory) set ok == true plus warnings.
PeAnalysis analyze(const ByteReader& reader);

}  // namespace directrun
