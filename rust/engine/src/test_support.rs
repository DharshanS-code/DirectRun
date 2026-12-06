//! Synthetic PE fixtures shared by the loader and mapper tests.
//!
//! Every image is generated in memory; no third-party executable is stored in
//! the repository. The fixtures are deliberately small and hand-encoded so a
//! test failure points at one field.

pub const FILE_LEN: usize = 0x400;
pub const NT: usize = 0x40;
pub const OPT: usize = 0x58;
pub const SECTION_TABLE: usize = 0x148;
pub const RAW: usize = 0x200;

pub fn put_u16(bytes: &mut [u8], offset: usize, value: u16) {
    bytes[offset..offset + 2].copy_from_slice(&value.to_le_bytes());
}

pub fn put_u32(bytes: &mut [u8], offset: usize, value: u32) {
    bytes[offset..offset + 4].copy_from_slice(&value.to_le_bytes());
}

pub fn put_u64(bytes: &mut [u8], offset: usize, value: u64) {
    bytes[offset..offset + 8].copy_from_slice(&value.to_le_bytes());
}

/// A minimal PE32+ image: one .text section, one import descriptor naming
/// KERNEL32.dll, and one relocation block with a single DIR64 entry at RVA
/// 0x1000 plus an ABSOLUTE padding entry.
pub fn synthetic_pe(machine: u16) -> Vec<u8> {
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
    put_u32(&mut bytes, OPT + 108, 16);
    put_u32(&mut bytes, OPT + 112 + 8, 0x1010);
    put_u32(&mut bytes, OPT + 112 + 8 + 4, 40);
    put_u32(&mut bytes, OPT + 112 + 5 * 8, 0x1060);
    put_u32(&mut bytes, OPT + 112 + 5 * 8 + 4, 12);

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

/// A minimal PE32 image with a 32-bit optional header. ARM64 Windows images are
/// PE32+, so this fixture exercises the parser's other branch with i386.
pub fn synthetic_pe32(machine: u16) -> Vec<u8> {
    let mut bytes = vec![0u8; FILE_LEN];
    put_u16(&mut bytes, 0, 0x5A4D);
    put_u32(&mut bytes, 0x3C, NT as u32);

    put_u32(&mut bytes, NT, 0x0000_4550);
    put_u16(&mut bytes, NT + 4, machine);
    put_u16(&mut bytes, NT + 6, 1);
    put_u16(&mut bytes, NT + 20, 0xE0);

    put_u16(&mut bytes, OPT, 0x10B);
    put_u32(&mut bytes, OPT + 16, 0x1000);
    put_u32(&mut bytes, OPT + 28, 0x0040_0000);
    put_u32(&mut bytes, OPT + 32, 0x1000);
    put_u32(&mut bytes, OPT + 36, 0x200);
    put_u32(&mut bytes, OPT + 56, 0x2000);
    put_u32(&mut bytes, OPT + 60, 0x200);
    put_u32(&mut bytes, OPT + 92, 16);

    let section_table = OPT + 0xE0;
    bytes[section_table..section_table + 8].copy_from_slice(b".text\0\0\0");
    put_u32(&mut bytes, section_table + 8, 0x100);
    put_u32(&mut bytes, section_table + 12, 0x1000);
    put_u32(&mut bytes, section_table + 16, 0x200);
    put_u32(&mut bytes, section_table + 20, RAW as u32);
    put_u32(&mut bytes, section_table + 36, 0x6000_0020);
    bytes
}
