//! Horizon gives each mod one screen, and its id must be the mod id (`base.rs`, `mod_screen_open`).
//! BMH uses that screen for two things, so this file keeps which one is open.
use mod_api::ClientHost;
use std::sync::Mutex;

#[derive(Clone, Copy, PartialEq)]
pub(crate) enum Owner {
    /// The empty screen that holds the input during the journey.
    Journey,
    /// The naming screen and the list of the Navigator's Amulet.
    Amulet,
}

static OWNER: Mutex<Option<Owner>> = Mutex::new(None);

pub(crate) fn is_open(host: &dyn ClientHost, owner: Owner) -> bool {
    host.mod_screen() == Some(crate::ID)
        && *OWNER.lock().unwrap_or_else(|error| error.into_inner()) == Some(owner)
}

/// True when the screen of `owner` is open after the call.
pub(crate) fn open(host: &mut dyn ClientHost, owner: Owner) -> bool {
    if host.mod_screen().is_some() {
        return is_open(host, owner);
    }
    if !host.mod_screen_open(crate::ID) {
        return false;
    }
    *OWNER.lock().unwrap_or_else(|error| error.into_inner()) = Some(owner);
    true
}

pub(crate) fn close(host: &mut dyn ClientHost, owner: Owner) {
    if is_open(host, owner) {
        host.mod_screen_close(crate::ID);
    }
}
