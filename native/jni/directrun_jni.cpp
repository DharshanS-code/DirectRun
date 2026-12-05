#include <jni.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cerrno>
#include <cstdio>
#include <string>

#include "directrun/pe_parser.h"

namespace {

class FdReader final : public directrun::ByteReader {
 public:
  explicit FdReader(int fd) : fd_(fd) {
    struct stat info {};
    if (fstat(fd_, &info) == 0 && info.st_size > 0) {
      size_ = static_cast<uint64_t>(info.st_size);
    }
  }

  uint64_t size() const override { return size_; }

  bool read(uint64_t offset, void* dst, size_t length) const override {
    auto* bytes = static_cast<uint8_t*>(dst);
    while (length > 0) {
      const ssize_t count = pread(fd_, bytes, length, static_cast<off_t>(offset));
      if (count < 0) {
        if (errno == EINTR) continue;
        return false;
      }
      if (count == 0) return false;
      bytes += count;
      offset += static_cast<uint64_t>(count);
      length -= static_cast<size_t>(count);
    }
    return true;
  }

 private:
  int fd_;
  uint64_t size_ = 0;
};

void appendEscaped(std::string& out, const std::string& value) {
  for (const unsigned char byte : value) {
    switch (byte) {
      case '"':
        out += "\\\"";
        break;
      case '\\':
        out += "\\\\";
        break;
      case '\n':
        out += "\\n";
        break;
      case '\r':
        out += "\\r";
        break;
      case '\t':
        out += "\\t";
        break;
      default:
        if (byte < 0x20 || byte == 0x7F) {
          char escaped[8];
          std::snprintf(escaped, sizeof escaped, "\\u%04x", byte);
          out += escaped;
        } else {
          out += static_cast<char>(byte);
        }
    }
  }
}

void appendString(std::string& out, const std::string& value) {
  out += '"';
  appendEscaped(out, value);
  out += '"';
}

std::string toJson(const directrun::PeAnalysis& analysis) {
  std::string out;
  out.reserve(512 + analysis.imports.size() * 96);

  out += "{\"ok\":";
  out += analysis.ok ? "true" : "false";
  out += ",\"error\":";
  appendString(out, analysis.error);
  out += ",\"fileSize\":";
  out += std::to_string(analysis.fileSize);
  out += ",\"format\":";
  appendString(out, analysis.format);
  out += ",\"machine\":";
  out += std::to_string(analysis.machine);
  out += ",\"architecture\":";
  appendString(out, analysis.architecture);
  out += ",\"subsystem\":";
  out += std::to_string(analysis.subsystem);
  out += ",\"subsystemName\":";
  appendString(out, analysis.subsystemName);
  out += ",\"imageBase\":";
  char imageBase[32];
  std::snprintf(imageBase, sizeof imageBase, "0x%llX",
                static_cast<unsigned long long>(analysis.imageBase));
  appendString(out, imageBase);
  out += ",\"sectionCount\":";
  out += std::to_string(analysis.sectionCount);
  out += ",\"characteristics\":";
  out += std::to_string(analysis.characteristics);

  out += ",\"sections\":[";
  for (size_t i = 0; i < analysis.sections.size(); ++i) {
    if (i != 0) out += ',';
    const auto& section = analysis.sections[i];
    out += "{\"name\":";
    appendString(out, section.name);
    out += ",\"virtualAddress\":";
    out += std::to_string(section.virtualAddress);
    out += ",\"virtualSize\":";
    out += std::to_string(section.virtualSize);
    out += ",\"rawSize\":";
    out += std::to_string(section.rawSize);
    out += '}';
  }
  out += ']';

  out += ",\"imports\":[";
  for (size_t i = 0; i < analysis.imports.size(); ++i) {
    if (i != 0) out += ',';
    const auto& import = analysis.imports[i];
    out += "{\"dll\":";
    appendString(out, import.dll);
    out += ",\"truncated\":";
    out += import.truncated ? "true" : "false";
    out += ",\"functions\":[";
    for (size_t j = 0; j < import.functions.size(); ++j) {
      if (j != 0) out += ',';
      appendString(out, import.functions[j]);
    }
    out += "]}";
  }
  out += ']';

  out += ",\"warnings\":[";
  for (size_t i = 0; i < analysis.warnings.size(); ++i) {
    if (i != 0) out += ',';
    appendString(out, analysis.warnings[i]);
  }
  out += "]}";
  return out;
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_dev_directrun_core_pe_PeAnalyzer_nativeAnalyze(JNIEnv* env, jobject /*thiz*/, jint fd) {
  const FdReader reader(fd);
  const directrun::PeAnalysis analysis = directrun::analyze(reader);
  const std::string json = toJson(analysis);
  return env->NewStringUTF(json.c_str());
}
