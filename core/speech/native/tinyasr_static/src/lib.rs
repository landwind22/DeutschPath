use std::ffi::{CStr, c_char};
use tinyasr::{Event, Files, Models, Options, Session, Word};

pub struct DpModels {
    inner: Models,
}

pub struct DpSession {
    session: Session<'static>,
    out: Vec<u8>,
}

const DEFAULT_THREADS: usize = 2;

unsafe fn write_err(msg: &str, err: *mut c_char, err_len: usize) {
    if err.is_null() || err_len == 0 {
        return;
    }
    let mut n = msg.len().min(err_len - 1);
    while !msg.is_char_boundary(n) {
        n -= 1;
    }
    unsafe {
        std::ptr::copy_nonoverlapping(msg.as_ptr(), err as *mut u8, n);
        *err.add(n) = 0;
    }
}

unsafe fn c_str<'a>(p: *const c_char) -> &'a str {
    if p.is_null() {
        return "";
    }
    unsafe { CStr::from_ptr(p) }.to_str().unwrap_or("")
}

fn put_c_string(out: &mut Vec<u8>, s: &str) -> *const c_char {
    out.clear();
    out.extend_from_slice(s.as_bytes());
    out.push(0);
    out.as_ptr() as *const c_char
}

fn push_u64(o: &mut String, mut n: u64) {
    let mut buf = [0u8; 20];
    let mut i = 20;
    loop {
        i -= 1;
        buf[i] = b'0' + (n % 10) as u8;
        n /= 10;
        if n == 0 {
            break;
        }
    }
    for &b in &buf[i..] {
        o.push(b as char);
    }
}

fn push_fixed(o: &mut String, v: f32, dp: u32) {
    if !v.is_finite() {
        o.push_str(if dp == 3 { "0.000" } else { "0.00" });
        return;
    }
    let scale = if dp == 3 { 1000.0f64 } else { 100.0f64 };
    let mut n = v as f64 * scale;
    if n < 0.0 {
        o.push('-');
        n = -n;
    }
    let scaled = (n + 0.5) as u64;
    let div = if dp == 3 { 1000 } else { 100 };
    push_u64(o, scaled / div);
    o.push('.');
    let frac = scaled % div;
    if dp == 3 {
        o.push((b'0' + (frac / 100) as u8) as char);
        o.push((b'0' + ((frac / 10) % 10) as u8) as char);
        o.push((b'0' + (frac % 10) as u8) as char);
    } else {
        o.push((b'0' + (frac / 10) as u8) as char);
        o.push((b'0' + (frac % 10) as u8) as char);
    }
}

fn escape_json_str(s: &str, o: &mut String) {
    o.push('"');
    for c in s.chars() {
        match c {
            '"' => o.push_str("\\\""),
            '\\' => o.push_str("\\\\"),
            '\n' => o.push_str("\\n"),
            '\r' => o.push_str("\\r"),
            '\t' => o.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                const HEX: &[u8; 16] = b"0123456789abcdef";
                let v = c as usize;
                o.push_str("\\u00");
                o.push(HEX[(v >> 4) & 15] as char);
                o.push(HEX[v & 15] as char);
            }
            c => o.push(c),
        }
    }
    o.push('"');
}

fn write_words(ws: &[Word], o: &mut String) {
    o.push('[');
    for (i, w) in ws.iter().enumerate() {
        if i > 0 {
            o.push(',');
        }
        o.push_str("{\"text\":");
        escape_json_str(&w.text, o);
        o.push_str(",\"start\":");
        push_fixed(o, w.start, 2);
        o.push_str(",\"end\":");
        push_fixed(o, w.end, 2);
        if w.join {
            o.push_str(",\"join\":true}");
        } else {
            o.push('}');
        }
    }
    o.push(']');
}

pub fn events_to_json(ev: &[Event]) -> String {
    let mut o = String::from("[");
    for (i, e) in ev.iter().enumerate() {
        if i > 0 {
            o.push(',');
        }
        match e {
            Event::Commit(ws) => {
                o.push_str("{\"type\":\"commit\",\"words\":");
                write_words(ws, &mut o);
                o.push('}');
            }
            Event::Replace(ws) => {
                o.push_str("{\"type\":\"replace\",\"words\":");
                write_words(ws, &mut o);
                o.push('}');
            }
            Event::Partial { open, tail } => {
                o.push_str("{\"type\":\"partial\",\"open\":");
                write_words(open, &mut o);
                o.push_str(",\"tail\":");
                write_words(tail, &mut o);
                o.push('}');
            }
            Event::Eou { at, p } => {
                o.push_str("{\"type\":\"eou\",\"at\":");
                push_fixed(&mut o, *at, 2);
                o.push_str(",\"p\":");
                push_fixed(&mut o, *p, 3);
                o.push('}');
            }
        }
    }
    o.push(']');
    o
}

#[unsafe(no_mangle)]
pub extern "C" fn dp_tinyasr_version() -> u32 {
    tinyasr::version()
}

/// # Safety
/// If non-null, `asr` and `vad` must be valid for reads of `asr_len` and `vad_len`
/// bytes respectively (each `<= isize::MAX`). If `err` is non-null, it must be valid
/// for writes of `err_len` bytes and must not alias `asr` or `vad`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_load(
    asr: *const u8,
    asr_len: usize,
    vad: *const u8,
    vad_len: usize,
    err: *mut c_char,
    err_len: usize,
) -> *mut DpModels {
    if asr.is_null() || asr_len == 0 {
        unsafe { write_err("no recognizer model", err, err_len) };
        return std::ptr::null_mut();
    }
    if vad.is_null() || vad_len == 0 {
        unsafe { write_err("no VAD model", err, err_len) };
        return std::ptr::null_mut();
    }
    let files = unsafe {
        Files {
            asr: std::slice::from_raw_parts(asr, asr_len),
            vad: std::slice::from_raw_parts(vad, vad_len),
        }
    };
    match Models::load(files) {
        Ok(mut inner) => {
            inner.set_threads(DEFAULT_THREADS);
            Box::into_raw(Box::new(DpModels { inner }))
        }
        Err(e) => {
            unsafe { write_err(e, err, err_len) };
            std::ptr::null_mut()
        }
    }
}

/// # Safety
/// If non-null, `asr_path` and `vad_path` must be valid NUL-terminated C strings.
/// If `err` is non-null, it must be valid for writes of `err_len` bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_load_file(
    asr_path: *const c_char,
    vad_path: *const c_char,
    err: *mut c_char,
    err_len: usize,
) -> *mut DpModels {
    let asr = unsafe { c_str(asr_path) };
    let vad = unsafe { c_str(vad_path) };
    if asr.is_empty() {
        unsafe { write_err("no recognizer model path", err, err_len) };
        return std::ptr::null_mut();
    }
    if vad.is_empty() {
        unsafe { write_err("no VAD model path", err, err_len) };
        return std::ptr::null_mut();
    }
    match Models::load_file(asr, vad) {
        Ok(mut inner) => {
            inner.set_threads(DEFAULT_THREADS);
            Box::into_raw(Box::new(DpModels { inner }))
        }
        Err(e) => {
            unsafe { write_err(e, err, err_len) };
            std::ptr::null_mut()
        }
    }
}

/// # Safety
/// `m` must be null or a handle returned by `dp_tinyasr_load` / `dp_tinyasr_load_file`
/// that has not yet been freed and has no live `DpSession` handles referencing it.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_free(m: *mut DpModels) {
    if !m.is_null() {
        drop(unsafe { Box::from_raw(m) });
    }
}

/// # Safety
/// If non-null, `m` must be a valid, live, properly aligned `DpModels` handle not
/// modified or freed concurrently. If non-null, `lang` must be a valid NUL-terminated
/// C string. If non-null, `err` must be valid for writes of `err_len` bytes.
/// Every `DpSession` created from `m` must be freed via `dp_tinyasr_session_free`
/// before calling `dp_tinyasr_free` on `m`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_session_new(
    m: *const DpModels,
    lang: *const c_char,
    beam: u32,
    low_cpu: i32,
    err: *mut c_char,
    err_len: usize,
) -> *mut DpSession {
    let Some(models): Option<&'static DpModels> = (unsafe { m.as_ref() }) else {
        unsafe { write_err("null models handle", err, err_len) };
        return std::ptr::null_mut();
    };
    let mut opt = Options::default();
    if beam > 0 {
        opt.beam = beam as usize;
    }
    opt.low_cpu = low_cpu != 0;
    let lang_str = unsafe { c_str(lang) };
    match Session::new(&models.inner, lang_str, opt) {
        Ok(session) => Box::into_raw(Box::new(DpSession {
            session,
            out: Vec::new(),
        })),
        Err(e) => {
            unsafe { write_err(&e, err, err_len) };
            std::ptr::null_mut()
        }
    }
}

/// # Safety
/// `s` must be null or a live handle from `dp_tinyasr_session_new` not accessed concurrently.
/// If `pcm` is non-null and `n > 0`, `pcm` must be properly aligned for `f32` and valid
/// for reads of `n` elements (`n * size_of::<f32>() <= isize::MAX`).
/// The returned pointer stays valid only until the next call on `s` or `dp_tinyasr_session_free(s)`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_session_push(
    s: *mut DpSession,
    pcm: *const f32,
    n: usize,
) -> *const c_char {
    let Some(s) = (unsafe { s.as_mut() }) else {
        return std::ptr::null();
    };
    let samples = if pcm.is_null() || n == 0 {
        &[]
    } else {
        unsafe { std::slice::from_raw_parts(pcm, n) }
    };
    let json = events_to_json(&s.session.push(samples));
    put_c_string(&mut s.out, &json)
}

/// # Safety
/// `s` must be null or a live handle from `dp_tinyasr_session_new` not accessed concurrently.
/// The returned pointer stays valid only until the next call on `s` or `dp_tinyasr_session_free(s)`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_session_finish(s: *mut DpSession) -> *const c_char {
    let Some(s) = (unsafe { s.as_mut() }) else {
        return std::ptr::null();
    };
    let json = events_to_json(&s.session.finish());
    put_c_string(&mut s.out, &json)
}

/// # Safety
/// `s` must be null or a handle returned by `dp_tinyasr_session_new` that has not yet been freed.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn dp_tinyasr_session_free(s: *mut DpSession) {
    if !s.is_null() {
        drop(unsafe { Box::from_raw(s) });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_matches_tinyasr_v10() {
        assert_eq!(dp_tinyasr_version(), 10);
    }

    #[test]
    fn events_to_json_formats_all_variants_and_escapes() {
        let events = [
            Event::Commit(vec![Word {
                text: "Grüße\t\"\\\n\r".into(),
                start: 0.0,
                end: 1.236,
                join: false,
            }]),
            Event::Replace(vec![Word {
                text: "A".into(),
                start: f32::NAN,
                end: f32::INFINITY,
                join: true,
            }]),
            Event::Partial {
                open: vec![Word {
                    text: "Guten".into(),
                    start: 0.1,
                    end: 0.4,
                    join: false,
                }],
                tail: vec![Word {
                    text: "Tag".into(),
                    start: 0.4,
                    end: 0.7,
                    join: true,
                }],
            },
            Event::Eou { at: 3.144, p: 0.9316 },
        ];
        let got = events_to_json(&events);
        assert_eq!(
            got,
            concat!(
                r#"[{"type":"commit","words":[{"text":"Grüße\t\"\\\n\r","start":0.00,"end":1.24}]},"#,
                r#"{"type":"replace","words":[{"text":"A","start":0.00,"end":0.00,"join":true}]},"#,
                r#"{"type":"partial","open":[{"text":"Guten","start":0.10,"end":0.40}],"tail":[{"text":"Tag","start":0.40,"end":0.70,"join":true}]},"#,
                r#"{"type":"eou","at":3.14,"p":0.932}]"#
            )
        );
    }

    #[test]
    fn load_rejects_null_and_corrupt_inputs_with_error_message() {
        let mut err = [0 as c_char; 256];
        let null_ptr = unsafe {
            dp_tinyasr_load(std::ptr::null(), 0, std::ptr::null(), 0, err.as_mut_ptr(), err.len())
        };
        assert!(null_ptr.is_null());
        let msg = unsafe { CStr::from_ptr(err.as_ptr()) }.to_str().unwrap();
        assert!(!msg.is_empty());

        err[0] = 0;
        let junk = b"not-a-model";
        let corrupt_ptr = unsafe {
            dp_tinyasr_load(
                junk.as_ptr(),
                junk.len(),
                junk.as_ptr(),
                junk.len(),
                err.as_mut_ptr(),
                err.len(),
            )
        };
        assert!(corrupt_ptr.is_null());
        let corrupt_msg = unsafe { CStr::from_ptr(err.as_ptr()) }.to_str().unwrap();
        assert!(!corrupt_msg.is_empty());

        unsafe {
            dp_tinyasr_free(std::ptr::null_mut());
            dp_tinyasr_session_free(std::ptr::null_mut());
            assert!(dp_tinyasr_session_push(std::ptr::null_mut(), std::ptr::null(), 0).is_null());
            assert!(dp_tinyasr_session_finish(std::ptr::null_mut()).is_null());
        }
    }

    #[test]
    fn load_file_accepts_non_bmp_utf8_path() {
        let dir = std::env::temp_dir().join(format!("dp_tinyasr_utf8_{}", std::process::id()));
        let _ = std::fs::create_dir_all(&dir);
        let vad_path = dir.join("\u{1F3A4}_vad.onnx");
        let asr_path = dir.join("\u{1F3A4}_asr.tzf");
        std::fs::write(&vad_path, b"not-an-onnx-model").unwrap();
        std::fs::write(&asr_path, b"not-a-tzf-model").unwrap();

        let mut err = [0 as c_char; 256];
        let asr = std::ffi::CString::new(asr_path.to_str().unwrap()).unwrap();
        let vad = std::ffi::CString::new(vad_path.to_str().unwrap()).unwrap();
        let ptr = unsafe {
            dp_tinyasr_load_file(asr.as_ptr(), vad.as_ptr(), err.as_mut_ptr(), err.len())
        };
        let _ = std::fs::remove_dir_all(&dir);
        assert!(ptr.is_null());
        let msg = unsafe { CStr::from_ptr(err.as_ptr()) }.to_str().unwrap();
        assert!(msg.contains("not a tinyasr model file"), "unexpected error: {msg}");
    }
}
