//! In-memory PE image construction (dry run).
//!
//! This module takes a PE file that [`crate::loader`] accepted, reserves a
//! bounded anonymous mapping, copies the headers and section raw data, applies
//! the ARM64 base relocations a real loader would apply, records the import DLLs
//! and function count, reads the first entry-point words, and then unmaps the
//! memory. It never marks the mapping executable, never resolves an import,
//! never creates a thread and never transfers control.
//!
//! The report is evidence that image construction works, not a compatibility or
//! execution claim. Instruction decoding, the Windows API layer, the CPU
//! translator and the display/console bridge remain unimplemented.

use serde::Serialize;

use crate::loader::{
    machine_name, parse, rva_to_offset, u16_at, u32_at, u64_at, Pe,
    IMAGE_DIRECTORY_ENTRY_BASERELOC, IMAGE_DIRECTORY_ENTRY_IMPORT, IMAGE_FILE_MACHINE_ARM64,
    MAX_DLL_NAME, MAX_IMPORT_DESCRIPTORS, MAX_RELOCATIONS, REL_BASED_ABSOLUTE, REL_BASED_DIR64,
};
#[cfg(unix)]
use crate::loader::read_descriptor;

/// A phone should not hand this much anonymous memory to one unverified image.
const MAX_MAPPED_IMAGE_BYTES: u64 = 128 * 1024 * 1024;
/// Bound the import thunk walk; the loader already bounds the descriptor count.
const MAX_IMPORT_FUNCTIONS: usize = 4096;
/// Keep the report readable; the full count is still reported.
const MAX_REPORTED_DLLS: usize = 32;
/// Four ARM64 instructions are enough to show that entry bytes exist.
const ENTRY_PROBE_BYTES: usize = 16;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ImageReport {
    /// True when a complete image was constructed and unmapped.
    pub built: bool,
    pub error: Option<String>,
    pub machine: String,
    pub preferred_base: u64,
    /// Address of the anonymous mapping used for the dry run.
    pub base_address: u64,
    /// `base_address - preferred_base`, the delta every DIR64 target received.
    pub relocation_delta: u64,
    pub image_size: u64,
    pub headers_copied: u64,
    pub sections_copied: usize,
    pub bytes_copied: u64,
    /// Bytes in the mapping not covered by the header or section copies. Fresh
    /// anonymous pages are zero-filled by the kernel.
    pub zero_filled_bytes: u64,
    pub relocations_applied: usize,
    /// Descriptors found, even when the reported name list is capped.
    pub import_dll_count: usize,
    pub import_function_count: usize,
    pub import_dlls: Vec<String>,
    /// True when a report bound was reached before the tables ended.
    pub imports_truncated: bool,
    pub entry_point: u32,
    pub entry_bytes: u64,
    pub entry_words: Vec<u32>,
    /// The anonymous mapping was released before this report was returned.
    pub discarded: bool,
    pub reasons: Vec<String>,
}

impl ImageReport {
    fn failed(error: String, machine: String, pe: Option<&Pe<'_>>) -> Self {
        ImageReport {
            built: false,
            error: Some(error),
            machine,
            preferred_base: pe.map(|pe| pe.image_base).unwrap_or(0),
            base_address: 0,
            relocation_delta: 0,
            image_size: pe.map(|pe| u64::from(pe.image_size)).unwrap_or(0),
            headers_copied: 0,
            sections_copied: 0,
            bytes_copied: 0,
            zero_filled_bytes: 0,
            relocations_applied: 0,
            import_dll_count: 0,
            import_function_count: 0,
            import_dlls: Vec::new(),
            imports_truncated: false,
            entry_point: pe.map(|pe| pe.entry_point).unwrap_or(0),
            entry_bytes: 0,
            entry_words: Vec::new(),
            discarded: false,
            reasons: Vec::new(),
        }
    }
}

struct ImportScan {
    dll_count: usize,
    function_count: usize,
    dlls: Vec<String>,
    truncated: bool,
}

/// Copies one descriptor's DLL name, bounded and printable.
fn c_string(bytes: &[u8], offset: usize) -> Option<String> {
    let limit = offset.checked_add(MAX_DLL_NAME)?.min(bytes.len());
    let slice = bytes.get(offset..limit)?;
    let end = slice.iter().position(|byte| *byte == 0)?;
    if end == 0 {
        return None;
    }
    Some(
        slice[..end]
            .iter()
            .map(|byte| {
                if byte.is_ascii_graphic() || *byte == b' ' {
                    *byte as char
                } else {
                    '?'
                }
            })
            .collect(),
    )
}

fn scan_imports(pe: &Pe) -> Result<ImportScan, String> {
    let mut scan = ImportScan {
        dll_count: 0,
        function_count: 0,
        dlls: Vec::new(),
        truncated: false,
    };
    let (rva, size) = pe.directories[IMAGE_DIRECTORY_ENTRY_IMPORT];
    if rva == 0 || size == 0 {
        return Ok(scan);
    }
    let start = rva_to_offset(pe, rva)
        .ok_or_else(|| "The import directory lies outside the file.".to_string())?;
    if size < 20 {
        return Err("The import directory is too small for one descriptor.".to_string());
    }
    let end = start.saturating_add(size as usize).min(pe.bytes.len());
    let mut offset = start;
    while offset + 20 <= end {
        if pe.bytes[offset..offset + 20].iter().all(|byte| *byte == 0) {
            break;
        }
        let name_rva = u32_at(pe.bytes, offset + 12).unwrap_or(0);
        let name_offset = rva_to_offset(pe, name_rva)
            .ok_or_else(|| "An import descriptor names a DLL outside the image.".to_string())?;
        let name = c_string(pe.bytes, name_offset)
            .ok_or_else(|| "An import descriptor has an unterminated DLL name.".to_string())?;
        scan.dll_count += 1;
        if scan.dlls.len() < MAX_REPORTED_DLLS {
            if !scan.dlls.contains(&name) {
                scan.dlls.push(name);
            }
        } else {
            scan.truncated = true;
        }

        let original = u32_at(pe.bytes, offset).unwrap_or(0);
        let first = u32_at(pe.bytes, offset + 16).unwrap_or(0);
        let table_rva = if original != 0 { original } else { first };
        if table_rva != 0 {
            let width = if pe.magic == 0x20B { 8usize } else { 4usize };
            let mut index = 0usize;
            loop {
                if index >= MAX_IMPORT_FUNCTIONS {
                    scan.truncated = true;
                    break;
                }
                let advance = (index * width) as u32;
                let entry_rva = match table_rva.checked_add(advance) {
                    Some(value) => value,
                    None => {
                        scan.truncated = true;
                        break;
                    }
                };
                let entry_offset = match rva_to_offset(pe, entry_rva) {
                    Some(value) => value,
                    None => {
                        // The thunk array left the raw data; stop rather than
                        // conclude the image is empty.
                        scan.truncated = true;
                        break;
                    }
                };
                let value = if width == 8 {
                    u64_at(pe.bytes, entry_offset)
                } else {
                    u32_at(pe.bytes, entry_offset).map(u64::from)
                };
                let value = match value {
                    Some(value) => value,
                    None => {
                        scan.truncated = true;
                        break;
                    }
                };
                if value == 0 {
                    break;
                }
                scan.function_count += 1;
                index += 1;
            }
        }

        offset += 20;
        if scan.dll_count >= MAX_IMPORT_DESCRIPTORS {
            scan.truncated = true;
            break;
        }
    }
    Ok(scan)
}

/// Applies the image's base relocations to a flat image buffer. Exposed for the
/// dry run and for tests that read the relocated value back.
pub(crate) fn apply_relocations(
    image: &mut [u8],
    pe: &Pe,
    actual_base: u64,
) -> Result<usize, String> {
    let (rva, size) = pe.directories[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if rva == 0 || size == 0 {
        return Err(
            "No base relocation directory exists, so the image could only load at its preferred base."
                .to_string(),
        );
    }
    let start = rva_to_offset(pe, rva)
        .ok_or_else(|| "The base relocation directory lies outside the file.".to_string())?;
    let end = start.saturating_add(size as usize).min(pe.bytes.len());
    let delta = actual_base.wrapping_sub(pe.image_base);
    let mut offset = start;
    let mut applied = 0usize;
    while offset + 8 <= end {
        let page = u32_at(pe.bytes, offset).unwrap_or(0);
        let block_size = u32_at(pe.bytes, offset + 4).unwrap_or(0) as usize;
        if block_size < 8 || block_size % 4 != 0 {
            return Err(format!(
                "A base relocation block at page 0x{page:X} has an invalid size."
            ));
        }
        let block_end = offset.saturating_add(block_size);
        if block_end > end {
            return Err("A base relocation block runs past the directory.".to_string());
        }
        let entries = (block_size - 8) / 2;
        for index in 0..entries {
            let entry = u16_at(pe.bytes, offset + 8 + index * 2).unwrap_or(0);
            let kind = entry >> 12;
            let target_rva = page.wrapping_add(u32::from(entry & 0x0FFF));
            match kind {
                REL_BASED_ABSOLUTE => {}
                REL_BASED_DIR64 => {
                    let target = target_rva as usize;
                    let target_end = target
                        .checked_add(8)
                        .ok_or_else(|| "A relocation target overflows.".to_string())?;
                    if target_end > image.len() {
                        return Err(format!(
                            "Relocation target RVA 0x{target_rva:X} lies outside the image."
                        ));
                    }
                    let mut raw = [0u8; 8];
                    raw.copy_from_slice(&image[target..target_end]);
                    let value = u64::from_le_bytes(raw).wrapping_add(delta);
                    image[target..target_end].copy_from_slice(&value.to_le_bytes());
                    applied += 1;
                    if applied > MAX_RELOCATIONS {
                        return Err("The relocation table exceeds the loader bound.".to_string());
                    }
                }
                other => {
                    return Err(format!(
                        "Base relocation type {other} is not supported on ARM64."
                    ));
                }
            }
        }
        offset = block_end;
    }
    Ok(applied)
}

/// Inspects and constructs already-read bytes. Never panics on malformed input.
pub fn dry_run_bytes(bytes: &[u8]) -> ImageReport {
    let pe = match parse(bytes) {
        Ok(pe) => pe,
        Err(error) => {
            return ImageReport::failed(error, "Unknown".to_string(), None);
        }
    };
    dry_run_pe(&pe)
}

/// Reads a file descriptor, then constructs and discards the image.
#[cfg(unix)]
pub fn dry_run_fd(fd: i32) -> ImageReport {
    match read_descriptor(fd) {
        Ok(bytes) => dry_run_bytes(&bytes),
        Err(error) => ImageReport::failed(error, "Unknown".to_string(), None),
    }
}

#[cfg(not(unix))]
pub fn dry_run_fd(_fd: i32) -> ImageReport {
    ImageReport::failed(
        "Image construction uses anonymous memory only on Unix hosts.".to_string(),
        "Unknown".to_string(),
        None,
    )
}

#[cfg(unix)]
fn dry_run_pe(pe: &Pe<'_>) -> ImageReport {
    let machine = machine_name(pe.machine).to_string();
    if pe.machine != IMAGE_FILE_MACHINE_ARM64 {
        return ImageReport::failed(
            format!(
                "Image construction is implemented for ARM64 images only; this file is {machine}."
            ),
            machine,
            Some(pe),
        );
    }
    if pe.image_size == 0 {
        return ImageReport::failed(
            "The image declares a zero size.".to_string(),
            machine,
            Some(pe),
        );
    }
    if u64::from(pe.image_size) > MAX_MAPPED_IMAGE_BYTES {
        return ImageReport::failed(
            format!(
                "The image declares {} bytes, above the {} byte dry-run bound.",
                pe.image_size, MAX_MAPPED_IMAGE_BYTES
            ),
            machine,
            Some(pe),
        );
    }
    if pe.size_of_headers == 0 || pe.size_of_headers > pe.image_size {
        return ImageReport::failed(
            "The header size is inconsistent with the image size.".to_string(),
            machine,
            Some(pe),
        );
    }
    let headers_len = (pe.size_of_headers as usize).min(pe.bytes.len());
    if headers_len == 0 {
        return ImageReport::failed(
            "The declared headers are not present in the file.".to_string(),
            machine,
            Some(pe),
        );
    }
    if pe.entry_point != 0 && pe.entry_point >= pe.image_size {
        return ImageReport::failed(
            format!("Entry point RVA 0x{:X} lies outside the image.", pe.entry_point),
            machine,
            Some(pe),
        );
    }

    let len = pe.image_size as usize;
    // SAFETY: the requested length is non-zero and bounded above; mmap either
    // returns a valid mapping of that length or MAP_FAILED.
    let raw_ptr = unsafe {
        libc::mmap(
            std::ptr::null_mut(),
            len,
            libc::PROT_READ | libc::PROT_WRITE,
            MAP_FLAGS,
            -1,
            0,
        )
    };
    if raw_ptr == libc::MAP_FAILED {
        return ImageReport::failed(
            format!("Could not reserve {len} bytes of anonymous memory."),
            machine,
            Some(pe),
        );
    }
    let mapping = Mapping {
        ptr: raw_ptr as *mut u8,
        len,
    };

    let result = (|| -> Result<ImageReport, String> {
        // SAFETY: mmap returned a writable mapping of exactly `len` bytes and
        // the guard keeps it alive until this closure returns.
        let image = unsafe { std::slice::from_raw_parts_mut(mapping.ptr, mapping.len) };

        // SAFETY: both ranges are valid for headers_len bytes; the source is
        // checked against the file and the destination is at the start of the
        // mapping, which is at least headers_len bytes long.
        unsafe {
            std::ptr::copy_nonoverlapping(pe.bytes.as_ptr(), image.as_mut_ptr(), headers_len);
        }

        let mut sections_copied = 0usize;
        let mut bytes_copied = 0u64;
        for (index, section) in pe.sections.iter().enumerate() {
            if section.raw_size == 0 {
                continue;
            }
            let source_start = section.raw_pointer as usize;
            let source_end = source_start
                .checked_add(section.raw_size as usize)
                .ok_or_else(|| format!("Section {index} raw range overflows."))?;
            if source_end > pe.bytes.len() {
                return Err(format!(
                    "Section {index} raw data runs past the end of the file."
                ));
            }
            let destination_start = section.virtual_address as usize;
            let destination_end = destination_start
                .checked_add(section.raw_size as usize)
                .ok_or_else(|| format!("Section {index} virtual range overflows."))?;
            if destination_end > len {
                return Err(format!(
                    "Section {index} raw data does not fit inside the declared image size."
                ));
            }
            image[destination_start..destination_end]
                .copy_from_slice(&pe.bytes[source_start..source_end]);
            sections_copied += 1;
            bytes_copied += u64::from(section.raw_size);
        }

        let relocations_applied = apply_relocations(image, pe, mapping.ptr as u64)?;
        let imports = scan_imports(pe)?;

        let entry_point = pe.entry_point;
        let mut entry_words = Vec::new();
        let entry_bytes = if entry_point != 0 {
            let start = entry_point as usize;
            let available = (len - start).min(ENTRY_PROBE_BYTES);
            for chunk in image[start..start + available].chunks_exact(4) {
                entry_words.push(u32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]));
            }
            available as u64
        } else {
            0
        };

        let copied = (headers_len as u64).saturating_add(bytes_copied);
        Ok(ImageReport {
            built: true,
            error: None,
            machine: machine.clone(),
            preferred_base: pe.image_base,
            base_address: mapping.ptr as u64,
            relocation_delta: (mapping.ptr as u64).wrapping_sub(pe.image_base),
            image_size: u64::from(pe.image_size),
            headers_copied: headers_len as u64,
            sections_copied,
            bytes_copied,
            zero_filled_bytes: (len as u64).saturating_sub(copied),
            relocations_applied,
            import_dll_count: imports.dll_count,
            import_function_count: imports.function_count,
            import_dlls: imports.dlls,
            imports_truncated: imports.truncated,
            entry_point,
            entry_bytes,
            entry_words,
            discarded: false,
            reasons: Vec::new(),
        })
    })();

    // The mapping guard is dropped here, before the report leaves the function.
    drop(mapping);
    match result {
        Ok(mut report) => {
            report.discarded = true;
            report
        }
        Err(error) => ImageReport::failed(error, machine, Some(pe)),
    }
}

#[cfg(not(unix))]
fn dry_run_pe(pe: &Pe<'_>) -> ImageReport {
    ImageReport::failed(
        "Image construction uses anonymous memory only on Unix hosts.".to_string(),
        machine_name(pe.machine).to_string(),
        Some(pe),
    )
}

#[cfg(unix)]
struct Mapping {
    ptr: *mut u8,
    len: usize,
}

#[cfg(unix)]
impl Drop for Mapping {
    fn drop(&mut self) {
        // SAFETY: the pointer and length are exactly what mmap returned.
        unsafe {
            libc::munmap(self.ptr as *mut libc::c_void, self.len);
        }
    }
}

#[cfg(unix)]
#[cfg(any(target_os = "linux", target_os = "android"))]
const MAP_FLAGS: libc::c_int = libc::MAP_PRIVATE | libc::MAP_ANONYMOUS;

#[cfg(unix)]
#[cfg(not(any(target_os = "linux", target_os = "android")))]
const MAP_FLAGS: libc::c_int = libc::MAP_PRIVATE | libc::MAP_ANON;

#[cfg(test)]
mod tests {
    use super::*;
    use crate::loader::IMAGE_FILE_MACHINE_AMD64;
    use crate::test_support::{put_u32, put_u64, synthetic_pe, synthetic_pe32, OPT, RAW};

    const PREFERRED_BASE: u64 = 0x1_4000_0000;

    #[test]
    fn arm64_image_is_built_then_discarded() {
        let mut bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        // Seed the relocation target so the build has something to move.
        put_u64(&mut bytes, RAW, PREFERRED_BASE + 0x500);
        let report = dry_run_bytes(&bytes);
        assert!(report.built, "error: {:?}", report.error);
        assert!(report.error.is_none());
        assert_eq!(report.machine, "ARM64");
        assert_eq!(report.preferred_base, PREFERRED_BASE);
        assert_ne!(report.base_address, 0);
        assert_eq!(
            report.relocation_delta,
            report.base_address.wrapping_sub(PREFERRED_BASE)
        );
        assert_eq!(report.image_size, 0x2000);
        assert_eq!(report.headers_copied, 0x200);
        assert_eq!(report.sections_copied, 1);
        assert_eq!(report.bytes_copied, 0x200);
        assert_eq!(report.zero_filled_bytes, 0x2000 - 0x400);
        assert_eq!(report.relocations_applied, 1);
        assert_eq!(report.import_dll_count, 1);
        assert_eq!(report.import_function_count, 0);
        assert_eq!(report.import_dlls, vec!["KERNEL32.dll".to_string()]);
        assert!(!report.imports_truncated);
        assert_eq!(report.entry_point, 0x1000);
        assert_eq!(report.entry_bytes, 16);
        assert_eq!(report.entry_words.len(), 4);
        assert!(report.discarded);
    }

    #[test]
    fn relocation_target_receives_the_delta() {
        let bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        let pe = parse(&bytes).expect("fixture parses");
        let mut image = vec![0u8; pe.image_size as usize];
        let original = PREFERRED_BASE + 0x500;
        image[0x1000..0x1008].copy_from_slice(&original.to_le_bytes());

        let actual = PREFERRED_BASE + 0x1234_0000;
        let applied = apply_relocations(&mut image, &pe, actual).expect("relocations apply");
        assert_eq!(applied, 1);
        let mut raw = [0u8; 8];
        raw.copy_from_slice(&image[0x1000..0x1008]);
        assert_eq!(u64::from_le_bytes(raw), actual + 0x500);
    }

    #[test]
    fn x86_64_image_is_not_built() {
        let report = dry_run_bytes(&synthetic_pe(IMAGE_FILE_MACHINE_AMD64));
        assert!(!report.built);
        assert!(!report.discarded);
        assert!(report.error.as_deref().unwrap_or("").contains("ARM64"));
        assert_eq!(report.machine, "x86-64");
    }

    #[test]
    fn oversized_image_is_not_built() {
        let mut bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        put_u32(&mut bytes, OPT + 56, 0x0800_0001);
        let report = dry_run_bytes(&bytes);
        assert!(!report.built);
        assert!(report.error.as_deref().unwrap_or("").contains("dry-run bound"));
    }

    #[test]
    fn truncated_input_is_not_built() {
        let bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        let report = dry_run_bytes(&bytes[..0x50]);
        assert!(!report.built);
        assert!(report.error.is_some());
        assert!(!report.discarded);
    }

    #[test]
    fn import_thunks_are_counted() {
        let mut bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        // FirstThunk at RVA 0x1080 (file 0x280): two entries then a terminator.
        put_u32(&mut bytes, 0x210 + 16, 0x1080);
        put_u64(&mut bytes, 0x280, 0x1040);
        put_u64(&mut bytes, 0x288, 0x1048);
        let report = dry_run_bytes(&bytes);
        assert!(report.built, "error: {:?}", report.error);
        assert_eq!(report.import_function_count, 2);
        assert_eq!(report.import_dll_count, 1);
    }

    #[test]
    fn pe32_image_is_refused_with_its_machine_named() {
        let report = dry_run_bytes(&synthetic_pe32(crate::loader::IMAGE_FILE_MACHINE_I386));
        assert!(!report.built);
        assert_eq!(report.machine, "x86");
        assert!(report.error.is_some());
    }

    #[test]
    fn malformed_input_never_panics() {
        // Deterministic xorshift: random buffers, then mutations of a valid PE.
        let mut state = 0x9E37_79B9_7F4A_7C15u64;
        let mut next = || {
            state ^= state << 13;
            state ^= state >> 7;
            state ^= state << 17;
            state
        };
        for length in 0..64usize {
            let mut bytes = vec![0u8; length];
            for byte in &mut bytes {
                *byte = next() as u8;
            }
            let _ = dry_run_bytes(&bytes);
        }
        let fixture = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        for _ in 0..512 {
            let mut bytes = fixture.clone();
            for _ in 0..4 {
                let offset = (next() as usize) % bytes.len();
                bytes[offset] = next() as u8;
            }
            let _ = dry_run_bytes(&bytes);
        }
    }
}
