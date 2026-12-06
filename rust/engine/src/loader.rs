//! PE image loader groundwork.
//!
//! This module reads a Windows PE image, validates its internal layout against
//! the host's ARM64 path, and reports what a loader would still need. It never
//! maps a page, never writes an image into memory and never transfers control.
//!
//! `layout_accepted` means "the file's structure could be mapped"; it is not a
//! compatibility or execution claim. Every report also carries the reasons the
//! image cannot run on this host, and the UI states that no instruction was
//! executed.

use serde::Serialize;

/// Refuse images whose parsed size would dominate a phone's memory.
const MAX_IMAGE_BYTES: u64 = 256 * 1024 * 1024;
/// More sections than any sane image needs.
const MAX_SECTIONS: usize = 96;
/// The loader inspects at most this many bytes from the descriptor.
const READ_CAP_BYTES: u64 = 64 * 1024 * 1024;
const MAX_IMPORT_DESCRIPTORS: usize = 256;
const MAX_RELOCATIONS: usize = 1_000_000;
const MAX_DLL_NAME: usize = 256;

const IMAGE_FILE_MACHINE_I386: u16 = 0x014C;
const IMAGE_FILE_MACHINE_AMD64: u16 = 0x8664;
const IMAGE_FILE_MACHINE_ARM64: u16 = 0xAA64;

const IMAGE_DIRECTORY_ENTRY_IMPORT: usize = 1;
const IMAGE_DIRECTORY_ENTRY_BASERELOC: usize = 5;
const IMAGE_DIRECTORY_COUNT: usize = 16;

/// IMAGE_REL_BASED_ABSOLUTE and IMAGE_REL_BASED_DIR64 cover ARM64 images.
const REL_BASED_ABSOLUTE: u16 = 0;
const REL_BASED_DIR64: u16 = 10;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LoadReport {
    /// True when the PE structure itself could be read.
    pub parsed: bool,
    pub error: Option<String>,
    pub machine: String,
    pub format: String,
    pub image_base: u64,
    pub entry_point: u32,
    pub image_size: u64,
    pub section_count: usize,
    pub relocation_count: usize,
    pub imported_dll_count: usize,
    /// Structure is valid for this host's ARM64 path. Never an execution claim.
    pub layout_accepted: bool,
    pub reasons: Vec<String>,
}

impl LoadReport {
    fn rejected(error: String) -> Self {
        LoadReport {
            parsed: false,
            error: Some(error),
            machine: "Unknown".to_string(),
            format: "Unknown".to_string(),
            image_base: 0,
            entry_point: 0,
            image_size: 0,
            section_count: 0,
            relocation_count: 0,
            imported_dll_count: 0,
            layout_accepted: false,
            reasons: Vec::new(),
        }
    }
}

#[derive(Debug, Clone, Copy)]
struct Section {
    virtual_address: u32,
    virtual_size: u32,
    raw_size: u32,
    raw_pointer: u32,
}

struct Pe<'a> {
    bytes: &'a [u8],
    machine: u16,
    magic: u16,
    image_base: u64,
    entry_point: u32,
    image_size: u32,
    size_of_headers: u32,
    section_alignment: u32,
    file_alignment: u32,
    directories: Vec<(u32, u32)>,
    sections: Vec<Section>,
}

fn u16_at(bytes: &[u8], offset: usize) -> Option<u16> {
    let end = offset.checked_add(2)?;
    let slice = bytes.get(offset..end)?;
    Some(u16::from_le_bytes([slice[0], slice[1]]))
}

fn u32_at(bytes: &[u8], offset: usize) -> Option<u32> {
    let end = offset.checked_add(4)?;
    let slice = bytes.get(offset..end)?;
    Some(u32::from_le_bytes([slice[0], slice[1], slice[2], slice[3]]))
}

fn u64_at(bytes: &[u8], offset: usize) -> Option<u64> {
    let end = offset.checked_add(8)?;
    let slice = bytes.get(offset..end)?;
    let mut raw = [0u8; 8];
    raw.copy_from_slice(slice);
    Some(u64::from_le_bytes(raw))
}

fn machine_name(machine: u16) -> &'static str {
    match machine {
        IMAGE_FILE_MACHINE_ARM64 => "ARM64",
        IMAGE_FILE_MACHINE_AMD64 => "x86-64",
        IMAGE_FILE_MACHINE_I386 => "x86",
        _ => "Unknown",
    }
}

fn rva_to_offset(pe: &Pe, rva: u32) -> Option<usize> {
    let rva = rva as u64;
    if rva < pe.size_of_headers as u64 {
        let offset = rva as usize;
        return (offset < pe.bytes.len()).then_some(offset);
    }
    for section in &pe.sections {
        let start = section.virtual_address as u64;
        let span = u64::from(section.virtual_size.max(section.raw_size));
        if rva >= start && rva - start < span {
            let delta = rva - start;
            if delta >= u64::from(section.raw_size) {
                // Virtual-only tail, such as .bss: there are no file bytes.
                return None;
            }
            let offset = u64::from(section.raw_pointer).checked_add(delta)?;
            return (offset < pe.bytes.len() as u64).then_some(offset as usize);
        }
    }
    None
}

fn parse(bytes: &[u8]) -> Result<Pe<'_>, String> {
    if u16_at(bytes, 0) != Some(0x5A4D) {
        return Err("The file does not begin with an MZ signature.".to_string());
    }
    let pe_offset = u32_at(bytes, 0x3C)
        .ok_or_else(|| "The DOS header is truncated.".to_string())? as usize;
    if u32_at(bytes, pe_offset) != Some(0x0000_4550) {
        return Err("The PE signature is missing or out of bounds.".to_string());
    }

    let coff = pe_offset
        .checked_add(4)
        .ok_or_else(|| "The PE header offset overflows.".to_string())?;
    let machine = u16_at(bytes, coff).ok_or_else(|| "The COFF header is truncated.".to_string())?;
    let section_count =
        u16_at(bytes, coff + 2).ok_or_else(|| "The COFF header is truncated.".to_string())? as usize;
    let optional_size = u16_at(bytes, coff + 16)
        .ok_or_else(|| "The COFF header is truncated.".to_string())? as usize;

    if section_count > MAX_SECTIONS {
        return Err(format!(
            "The image declares {section_count} sections, above the {MAX_SECTIONS} section bound."
        ));
    }

    let optional = coff
        .checked_add(20)
        .ok_or_else(|| "The optional header offset overflows.".to_string())?;
    let optional_end = optional
        .checked_add(optional_size)
        .ok_or_else(|| "The optional header size overflows.".to_string())?;
    if optional_end > bytes.len() || optional_size < 96 {
        return Err("The optional header is truncated.".to_string());
    }

    let magic = u16_at(bytes, optional).ok_or_else(|| "The optional header is truncated.".to_string())?;
    let (image_base, directories_offset, directory_count_offset) = match magic {
        0x20B => (
            u64_at(bytes, optional + 24)
                .ok_or_else(|| "The optional header is truncated.".to_string())?,
            optional + 112,
            optional + 108,
        ),
        0x10B => (
            u64::from(
                u32_at(bytes, optional + 28)
                    .ok_or_else(|| "The optional header is truncated.".to_string())?,
            ),
            optional + 96,
            optional + 92,
        ),
        other => return Err(format!("Unknown optional header magic 0x{other:04X}.")),
    };

    let entry_point = u32_at(bytes, optional + 16)
        .ok_or_else(|| "The optional header is truncated.".to_string())?;
    let section_alignment = u32_at(bytes, optional + 32)
        .ok_or_else(|| "The optional header is truncated.".to_string())?;
    let file_alignment = u32_at(bytes, optional + 36)
        .ok_or_else(|| "The optional header is truncated.".to_string())?;
    let image_size = u32_at(bytes, optional + 56)
        .ok_or_else(|| "The optional header is truncated.".to_string())?;
    let size_of_headers = u32_at(bytes, optional + 60)
        .ok_or_else(|| "The optional header is truncated.".to_string())?;

    let declared_directories =
        u32_at(bytes, directory_count_offset).unwrap_or(0) as usize;
    let mut directories = vec![(0u32, 0u32); IMAGE_DIRECTORY_COUNT];
    for index in 0..IMAGE_DIRECTORY_COUNT.min(declared_directories) {
        let offset = directories_offset + index * 8;
        if offset + 8 > optional_end {
            break;
        }
        let rva = u32_at(bytes, offset).unwrap_or(0);
        let size = u32_at(bytes, offset + 4).unwrap_or(0);
        directories[index] = (rva, size);
    }

    let section_table = optional_end;
    let section_table_end = section_table
        .checked_add(section_count * 40)
        .ok_or_else(|| "The section table size overflows.".to_string())?;
    if section_table_end > bytes.len() {
        return Err("The section table is truncated.".to_string());
    }

    let mut sections = Vec::with_capacity(section_count);
    for index in 0..section_count {
        let base = section_table + index * 40;
        sections.push(Section {
            virtual_size: u32_at(bytes, base + 8).unwrap_or(0),
            virtual_address: u32_at(bytes, base + 12).unwrap_or(0),
            raw_size: u32_at(bytes, base + 16).unwrap_or(0),
            raw_pointer: u32_at(bytes, base + 20).unwrap_or(0),
        });
    }

    Ok(Pe {
        bytes,
        machine,
        magic,
        image_base,
        entry_point,
        image_size,
        size_of_headers,
        section_alignment,
        file_alignment,
        directories,
        sections,
    })
}

fn validate_layout(pe: &Pe, reasons: &mut Vec<String>) {
    if pe.machine != IMAGE_FILE_MACHINE_ARM64 {
        match pe.machine {
            IMAGE_FILE_MACHINE_AMD64 => reasons.push(
                "The file is x86-64 and needs a CPU translator such as Box64 or FEX."
                    .to_string(),
            ),
            IMAGE_FILE_MACHINE_I386 => reasons.push(
                "The file is 32-bit x86 and needs a 32-bit CPU translation path.".to_string(),
            ),
            other => reasons.push(format!(
                "Machine type 0x{other:04X} has no execution path on this host."
            )),
        }
    }

    if pe.image_size == 0 {
        reasons.push("The image declares a zero size.".to_string());
    } else if u64::from(pe.image_size) > MAX_IMAGE_BYTES {
        reasons.push(format!(
            "The image declares {} bytes, above the {} byte loader bound.",
            pe.image_size, MAX_IMAGE_BYTES
        ));
    }

    if pe.size_of_headers == 0 || pe.size_of_headers > pe.image_size {
        reasons.push("The header size is inconsistent with the image size.".to_string());
    }
    if pe.size_of_headers as usize > pe.bytes.len() {
        reasons.push("The declared header size is larger than the file.".to_string());
    }

    let section_alignment_ok = pe.section_alignment.is_power_of_two();
    let file_alignment_ok =
        pe.file_alignment.is_power_of_two() && (0x200..=0x10000).contains(&pe.file_alignment);
    if !section_alignment_ok || !file_alignment_ok || pe.section_alignment < pe.file_alignment {
        reasons.push(format!(
            "Section alignment {} and file alignment {} are not a valid pair.",
            pe.section_alignment, pe.file_alignment
        ));
    }

    if pe.entry_point != 0 && pe.entry_point >= pe.image_size {
        reasons.push(format!(
            "Entry point RVA 0x{:X} lies outside the image.",
            pe.entry_point
        ));
    }

    for (index, section) in pe.sections.iter().enumerate() {
        let span = u64::from(section.virtual_size.max(section.raw_size));
        let virtual_end = u64::from(section.virtual_address).saturating_add(span);
        if virtual_end > u64::from(pe.image_size) {
            reasons.push(format!(
                "Section {index} extends past the declared image size."
            ));
        }
        if section.raw_size > 0 {
            let raw_end = u64::from(section.raw_pointer) + u64::from(section.raw_size);
            if raw_end > pe.bytes.len() as u64 {
                reasons.push(format!(
                    "Section {index} raw data runs past the end of the file."
                ));
            }
            let aligned = pe.file_alignment != 0
                && section.raw_pointer % pe.file_alignment == 0
                && section.raw_size % pe.file_alignment == 0;
            if !aligned {
                reasons.push(format!(
                    "Section {index} raw offset or size is not file-aligned."
                ));
            }
        }
    }
}

fn count_relocations(pe: &Pe, reasons: &mut Vec<String>) -> usize {
    let (rva, size) = pe.directories[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if rva == 0 || size == 0 {
        reasons.push(
            "No base relocation directory exists, so the image could only load at its preferred base."
                .to_string(),
        );
        return 0;
    }
    let start = match rva_to_offset(pe, rva) {
        Some(offset) => offset,
        None => {
            reasons.push("The base relocation directory lies outside the file.".to_string());
            return 0;
        }
    };
    let end = start.saturating_add(size as usize).min(pe.bytes.len());
    let mut offset = start;
    let mut counted = 0usize;
    while offset + 8 <= end {
        let page = u32_at(pe.bytes, offset).unwrap_or(0);
        let block_size = u32_at(pe.bytes, offset + 4).unwrap_or(0) as usize;
        if block_size < 8 || block_size % 4 != 0 {
            reasons.push(format!(
                "A base relocation block at page 0x{page:X} has an invalid size."
            ));
            break;
        }
        let block_end = offset.saturating_add(block_size);
        if block_end > end {
            reasons.push("A base relocation block runs past the directory.".to_string());
            break;
        }
        let entries = (block_size - 8) / 2;
        for index in 0..entries {
            let entry = u16_at(pe.bytes, offset + 8 + index * 2).unwrap_or(0);
            let kind = entry >> 12;
            match kind {
                REL_BASED_ABSOLUTE => {}
                REL_BASED_DIR64 => counted += 1,
                other => {
                    reasons.push(format!(
                        "Base relocation type {other} is not supported on ARM64."
                    ));
                }
            }
            if counted > MAX_RELOCATIONS {
                reasons.push("The relocation table exceeds the inspection bound.".to_string());
                return counted;
            }
        }
        offset = block_end;
    }
    counted
}

fn count_imports(pe: &Pe, reasons: &mut Vec<String>) -> usize {
    let (rva, size) = pe.directories[IMAGE_DIRECTORY_ENTRY_IMPORT];
    if rva == 0 || size == 0 {
        return 0;
    }
    let start = match rva_to_offset(pe, rva) {
        Some(offset) => offset,
        None => {
            reasons.push("The import directory lies outside the file.".to_string());
            return 0;
        }
    };
    if size < 20 {
        reasons.push("The import directory is too small for one descriptor.".to_string());
        return 0;
    }
    let end = start
        .saturating_add(size as usize)
        .min(pe.bytes.len());
    let mut offset = start;
    let mut count = 0usize;
    while offset + 20 <= end {
        let descriptor = &pe.bytes[offset..offset + 20];
        if descriptor.iter().all(|byte| *byte == 0) {
            break;
        }
        let name_rva = u32_at(pe.bytes, offset + 12).unwrap_or(0);
        match rva_to_offset(pe, name_rva) {
            Some(name_offset) => {
                let limit = (name_offset + MAX_DLL_NAME).min(pe.bytes.len());
                let terminated = pe.bytes[name_offset..limit].contains(&0);
                if !terminated {
                    reasons.push(format!(
                        "Import descriptor {count} has an unterminated DLL name."
                    ));
                }
            }
            None => reasons.push(format!(
                "Import descriptor {count} names a DLL outside the image."
            )),
        }
        count += 1;
        if count >= MAX_IMPORT_DESCRIPTORS {
            reasons.push("The import table exceeds the inspection bound.".to_string());
            break;
        }
        offset += 20;
    }
    count
}

/// Inspects already-read bytes. Never panics on malformed input.
pub fn inspect_bytes(bytes: &[u8]) -> LoadReport {
    let pe = match parse(bytes) {
        Ok(pe) => pe,
        Err(error) => return LoadReport::rejected(error),
    };

    let mut reasons = Vec::new();
    validate_layout(&pe, &mut reasons);
    let relocation_count = count_relocations(&pe, &mut reasons);
    let imported_dll_count = count_imports(&pe, &mut reasons);

    let format = if pe.magic == 0x20B { "PE32+" } else { "PE32" };
    let layout_accepted = pe.machine == IMAGE_FILE_MACHINE_ARM64 && reasons.is_empty();

    LoadReport {
        parsed: true,
        error: None,
        machine: machine_name(pe.machine).to_string(),
        format: format.to_string(),
        image_base: pe.image_base,
        entry_point: pe.entry_point,
        image_size: u64::from(pe.image_size),
        section_count: pe.sections.len(),
        relocation_count,
        imported_dll_count,
        layout_accepted,
        reasons,
    }
}

/// Reads a file descriptor without changing its offset. The descriptor is
/// supplied by the Android storage picker and is read-only.
#[cfg(unix)]
pub fn inspect_fd(fd: i32) -> LoadReport {
    match read_descriptor(fd) {
        Ok(bytes) => inspect_bytes(&bytes),
        Err(error) => LoadReport::rejected(error),
    }
}

#[cfg(not(unix))]
pub fn inspect_fd(_fd: i32) -> LoadReport {
    LoadReport::rejected("The loader reads descriptors only on Unix hosts.".to_string())
}

#[cfg(unix)]
fn read_descriptor(fd: i32) -> Result<Vec<u8>, String> {
    // SAFETY: fstat writes into a zeroed, correctly sized stat structure.
    let mut stat: libc::stat = unsafe { std::mem::zeroed() };
    if unsafe { libc::fstat(fd, &mut stat) } != 0 {
        return Err("Could not stat the selected descriptor.".to_string());
    }
    let size = stat.st_size;
    if size <= 0 {
        return Err("The selected file is empty.".to_string());
    }
    if size as u64 > READ_CAP_BYTES {
        return Err(format!(
            "The file is {size} bytes, above the {READ_CAP_BYTES} byte loader inspection cap."
        ));
    }

    let mut buffer = vec![0u8; size as usize];
    let mut filled = 0usize;
    while filled < buffer.len() {
        // SAFETY: the destination is the uninitialised tail of an owned buffer
        // and the length never exceeds that tail.
        let read = unsafe {
            libc::pread(
                fd,
                buffer[filled..].as_mut_ptr() as *mut libc::c_void,
                buffer.len() - filled,
                filled as libc::off_t,
            )
        };
        if read < 0 {
            let error = std::io::Error::last_os_error();
            if error.kind() == std::io::ErrorKind::Interrupted {
                continue;
            }
            return Err(format!("Could not read the selected file: {error}"));
        }
        if read == 0 {
            break;
        }
        filled += read as usize;
    }
    buffer.truncate(filled);
    Ok(buffer)
}

#[cfg(test)]
mod tests {
    use super::*;

    const FILE_LEN: usize = 0x400;
    const NT: usize = 0x40;
    const OPT: usize = 0x58;
    const SECTION_TABLE: usize = 0x148;
    const RAW: usize = 0x200;

    fn put_u16(bytes: &mut [u8], offset: usize, value: u16) {
        bytes[offset..offset + 2].copy_from_slice(&value.to_le_bytes());
    }

    fn put_u32(bytes: &mut [u8], offset: usize, value: u32) {
        bytes[offset..offset + 4].copy_from_slice(&value.to_le_bytes());
    }

    fn put_u64(bytes: &mut [u8], offset: usize, value: u64) {
        bytes[offset..offset + 8].copy_from_slice(&value.to_le_bytes());
    }

    /// A minimal PE32+ image: one .text section, one import descriptor and one
    /// DIR64 relocation.
    fn synthetic_pe(machine: u16) -> Vec<u8> {
        let mut bytes = vec![0u8; FILE_LEN];
        put_u16(&mut bytes, 0, 0x5A4D);
        put_u32(&mut bytes, 0x3C, NT as u32);

        put_u32(&mut bytes, NT, 0x0000_4550);
        put_u16(&mut bytes, NT + 4, machine);
        put_u16(&mut bytes, NT + 6, 1);
        put_u16(&mut bytes, NT + 20, 0xF0);

        put_u16(&mut bytes, OPT, 0x20B);
        put_u32(&mut bytes, OPT + 16, 0x1000);
        put_u64(&mut bytes, OPT + 24, 0x1_4000_0000);
        put_u32(&mut bytes, OPT + 32, 0x1000);
        put_u32(&mut bytes, OPT + 36, 0x200);
        put_u32(&mut bytes, OPT + 56, 0x2000);
        put_u32(&mut bytes, OPT + 60, 0x200);
        put_u32(&mut bytes, OPT + 108, IMAGE_DIRECTORY_COUNT as u32);
        put_u32(&mut bytes, OPT + 112 + IMAGE_DIRECTORY_ENTRY_IMPORT * 8, 0x1010);
        put_u32(
            &mut bytes,
            OPT + 112 + IMAGE_DIRECTORY_ENTRY_IMPORT * 8 + 4,
            40,
        );
        put_u32(&mut bytes, OPT + 112 + IMAGE_DIRECTORY_ENTRY_BASERELOC * 8, 0x1060);
        put_u32(
            &mut bytes,
            OPT + 112 + IMAGE_DIRECTORY_ENTRY_BASERELOC * 8 + 4,
            12,
        );

        bytes[SECTION_TABLE..SECTION_TABLE + 8].copy_from_slice(b".text\0\0\0");
        put_u32(&mut bytes, SECTION_TABLE + 8, 0x100);
        put_u32(&mut bytes, SECTION_TABLE + 12, 0x1000);
        put_u32(&mut bytes, SECTION_TABLE + 16, 0x200);
        put_u32(&mut bytes, SECTION_TABLE + 20, RAW as u32);
        put_u32(&mut bytes, SECTION_TABLE + 36, 0x6000_0020);

        // Import descriptor at RVA 0x1010, name at RVA 0x1040.
        put_u32(&mut bytes, 0x210 + 12, 0x1040);
        bytes[0x240..0x24D].copy_from_slice(b"KERNEL32.dll\0");

        // Relocation block at RVA 0x1060: one DIR64 entry plus one ABSOLUTE.
        put_u32(&mut bytes, 0x260, 0x1000);
        put_u32(&mut bytes, 0x264, 12);
        put_u16(&mut bytes, 0x268, 0xA000);
        put_u16(&mut bytes, 0x26A, 0);
        bytes
    }

    #[test]
    fn arm64_image_is_layout_accepted() {
        let report = inspect_bytes(&synthetic_pe(IMAGE_FILE_MACHINE_ARM64));
        assert!(report.parsed);
        assert!(report.error.is_none());
        assert_eq!(report.machine, "ARM64");
        assert_eq!(report.format, "PE32+");
        assert_eq!(report.image_base, 0x1_4000_0000);
        assert_eq!(report.entry_point, 0x1000);
        assert_eq!(report.section_count, 1);
        assert_eq!(report.relocation_count, 1);
        assert_eq!(report.imported_dll_count, 1);
        assert!(report.layout_accepted, "reasons: {:?}", report.reasons);
        assert!(report.reasons.is_empty());
    }

    #[test]
    fn x86_64_image_is_parsed_but_refused() {
        let report = inspect_bytes(&synthetic_pe(IMAGE_FILE_MACHINE_AMD64));
        assert!(report.parsed);
        assert_eq!(report.machine, "x86-64");
        assert!(!report.layout_accepted);
        assert!(report.reasons.iter().any(|r| r.contains("translator")));
    }

    #[test]
    fn truncated_file_is_rejected() {
        let bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        let report = inspect_bytes(&bytes[..0x50]);
        assert!(!report.parsed);
        assert!(report.error.is_some());
        assert!(!report.layout_accepted);
    }

    #[test]
    fn section_beyond_the_file_is_reported() {
        let mut bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        put_u32(&mut bytes, SECTION_TABLE + 20, 0x300);
        let report = inspect_bytes(&bytes);
        assert!(report.parsed);
        assert!(!report.layout_accepted);
        assert!(report.reasons.iter().any(|r| r.contains("raw data")));
    }

    #[test]
    fn unsupported_relocation_type_is_reported() {
        let mut bytes = synthetic_pe(IMAGE_FILE_MACHINE_ARM64);
        put_u16(&mut bytes, 0x268, 0x3000);
        let report = inspect_bytes(&bytes);
        assert!(report.parsed);
        assert!(!report.layout_accepted);
        assert!(report.reasons.iter().any(|r| r.contains("relocation type")));
    }

    #[test]
    fn not_a_pe_is_rejected() {
        let report = inspect_bytes(&[0u8; 64]);
        assert!(!report.parsed);
        assert!(report.error.is_some());
    }
}
