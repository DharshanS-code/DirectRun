//! JNI surface consumed by `dev.directrun.core.engine.NativeEngine`.
//!
//! Every entry point returns null instead of throwing: the Kotlin side already
//! treats a missing library or a rejected request as "probe unavailable".

use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

fn to_jstring(env: &mut JNIEnv, value: Option<String>) -> jstring {
    match value {
        Some(json) => env
            .new_string(json)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_directrun_core_engine_NativeEngine_nativeProbe(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let payload = std::panic::catch_unwind(|| {
        serde_json::to_string(&crate::host::probe()).ok()
    })
    .ok()
    .flatten();
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_dev_directrun_core_engine_NativeEngine_nativePlan(
    mut env: JNIEnv,
    _class: JClass,
    request: JString,
) -> jstring {
    let input = match env.get_string(&request) {
        Ok(value) => value.to_string_lossy().into_owned(),
        Err(_) => return std::ptr::null_mut(),
    };
    let payload = std::panic::catch_unwind(|| {
        let request: crate::plan::EngineRequest = serde_json::from_str(&input).ok()?;
        serde_json::to_string(&crate::plan::evaluate(&request)).ok()
    })
    .ok()
    .flatten();
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_dev_directrun_core_engine_NativeEngine_nativeLoad(
    mut env: JNIEnv,
    _class: JClass,
    file_descriptor: jint,
) -> jstring {
    let payload = std::panic::catch_unwind(|| {
        serde_json::to_string(&crate::loader::inspect_fd(file_descriptor)).ok()
    })
    .ok()
    .flatten();
    to_jstring(&mut env, payload)
}

#[no_mangle]
pub extern "system" fn Java_dev_directrun_core_engine_NativeEngine_nativeDryRun(
    mut env: JNIEnv,
    _class: JClass,
    file_descriptor: jint,
) -> jstring {
    let payload = std::panic::catch_unwind(|| {
        serde_json::to_string(&crate::mapper::dry_run_fd(file_descriptor)).ok()
    })
    .ok()
    .flatten();
    to_jstring(&mut env, payload)
}
