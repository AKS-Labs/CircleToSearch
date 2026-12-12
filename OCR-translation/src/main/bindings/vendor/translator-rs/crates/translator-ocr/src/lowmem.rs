//! Low-RAM device detection for the still-image OCR path.
//!
//! On a ~4 GB phone (SD835, 3.8 GB usable) one full-screen still OCR run grew the
//! process to ~1.4 GB and lmkd killed most other apps (launcher included). On such
//! devices the pipeline trades a little speed for memory: fewer parallel sessions,
//! a smaller detector input, and detector/ink buffers freed right after use.

use std::sync::OnceLock;

/// Devices with less physical RAM than this get the low-memory settings.
const LOW_RAM_THRESHOLD_KB: u64 = 6 * 1024 * 1024;

/// Detector input cap (pixels) on low-RAM devices. Detector activation memory grows
/// linearly with input pixels (~170 MB per megapixel measured on the PP-OCRv6 small
/// detector); 1.2 MP instead of the default 1400² ≈ 1.96 MP produced the same
/// recognized text on a 1440x2880 chat screenshot. Recognition still crops from the
/// full-resolution image, so only box localization sees the smaller input.
pub const LOW_RAM_DET_MAX_PIXELS: u32 = 1_200_000;

/// Rec sessions per loaded script on low-RAM devices (default 4). Each session keeps
/// its own copy of the weights and activation buffers.
pub const LOW_RAM_REC_SESSIONS: usize = 2;

/// Ink-matte sessions on low-RAM devices (default: one per rayon worker, up to 8).
pub const LOW_RAM_INK_SESSIONS: usize = 4;

/// True when the device's total RAM is below [`LOW_RAM_THRESHOLD_KB`]. Read once from
/// `/proc/meminfo`; if it can't be read, assume a normal device.
pub fn low_ram_device() -> bool {
    static LOW: OnceLock<bool> = OnceLock::new();
    *LOW.get_or_init(|| {
        let total_kb = std::fs::read_to_string("/proc/meminfo")
            .ok()
            .and_then(|s| {
                s.lines()
                    .find(|l| l.starts_with("MemTotal:"))
                    .and_then(|l| l.split_whitespace().nth(1))
                    .and_then(|v| v.parse::<u64>().ok())
            });
        let low = matches!(total_kb, Some(kb) if kb < LOW_RAM_THRESHOLD_KB);
        log::info!("ppocr low-RAM mode: {low} (MemTotal={total_kb:?} kB)");
        low
    })
}
