package com.example.miboxremote

object HidDescriptors {
    const val REPORT_ID_KEYBOARD = 1
    const val REPORT_ID_CONSUMER = 2

    // Combined Boot-style Keyboard (ID 1, 8 bytes) + 16-bit Consumer Control (ID 2, 2 bytes)
    val REPORT_DESCRIPTOR: ByteArray = intArrayOf(
        // Report ID 1: Standard Keyboard
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x06,       // Usage (Keyboard)
        0xA1, 0x01,       // Collection (Application)
        0x85, REPORT_ID_KEYBOARD,
        0x05, 0x07,       //   Usage Page (Key Codes)
        0x19, 0xE0,       //   Usage Minimum (Left Ctrl)
        0x29, 0xE7,       //   Usage Maximum (Right GUI)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x01,       //   Logical Maximum (1)
        0x75, 0x01,       //   Report Size (1)
        0x95, 0x08,       //   Report Count (8)
        0x81, 0x02,       //   Input (Data, Variable, Absolute) - Modifier byte
        0x95, 0x01,       //   Report Count (1)
        0x75, 0x08,       //   Report Size (8)
        0x81, 0x01,       //   Input (Constant) - Reserved byte
        0x95, 0x06,       //   Report Count (6)
        0x75, 0x08,       //   Report Size (8)
        0x15, 0x00,       //   Logical Minimum (0)
        0x25, 0x65,       //   Logical Maximum (101)
        0x05, 0x07,       //   Usage Page (Key Codes)
        0x19, 0x00,       //   Usage Minimum (0)
        0x29, 0x65,       //   Usage Maximum (101)
        0x81, 0x00,       //   Input (Data, Array) - 6 keycodes
        0xC0,             // End Collection

        // Report ID 2: Consumer Control (16-bit usage, little-endian)
        0x05, 0x0C,       // Usage Page (Consumer)
        0x09, 0x01,       // Usage (Consumer Control)
        0xA1, 0x01,       // Collection (Application)
        0x85, REPORT_ID_CONSUMER,
        0x15, 0x00,       //   Logical Minimum (0)
        0x26, 0xFF, 0x03, //   Logical Maximum (1023 = 0x03FF)
        0x19, 0x00,       //   Usage Minimum (0)
        0x2A, 0xFF, 0x03, //   Usage Maximum (1023 = 0x03FF)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x00,       //   Input (Data, Array)
        0xC0              // End Collection
    ).map { it.toByte() }.toByteArray()

    // Verified USB HID Consumer Page (0x0C) usages mapped in Linux hid-input.c & Android Generic.kl
    const val KEY_POWER       = 0x0030
    const val KEY_MENU        = 0x0040
    const val KEY_OK          = 0x0041 // Menu Pick -> KEY_SELECT / DPAD_CENTER
    const val KEY_UP          = 0x0042 // Menu Up
    const val KEY_DOWN        = 0x0043 // Menu Down
    const val KEY_LEFT        = 0x0044 // Menu Left
    const val KEY_RIGHT       = 0x0045 // Menu Right
    const val KEY_FAST_FWD    = 0x00B3
    const val KEY_REWIND      = 0x00B4
    const val KEY_NEXT        = 0x00B5
    const val KEY_PREV        = 0x00B6
    const val KEY_STOP        = 0x00B7
    const val KEY_PLAY_PAUSE  = 0x00CD
    const val KEY_MUTE        = 0x00E2
    const val KEY_VOL_UP      = 0x00E9
    const val KEY_VOL_DOWN    = 0x00EA
    const val KEY_SETTINGS    = 0x019F
    const val KEY_ALL_APPS    = 0x01A2
    const val KEY_SEARCH      = 0x0221 // AC Search
    const val KEY_HOME        = 0x0223 // AC Home
    const val KEY_BACK        = 0x0224 // AC Back

    // Keyboard Page (0x07) helpers
    const val KB_ENTER        = 0x28.toByte()
    const val KB_ESCAPE       = 0x29.toByte()
    const val KB_BACKSPACE    = 0x2A.toByte()
    private const val MOD_SHIFT = 0x02.toByte()

    /** Maps printable US-QWERTY ASCII chars to Pair(modifier, hidKeyCode). */
    fun asciiToHid(ch: Char): Pair<Byte, Byte>? = when (ch) {
        in 'a'..'z' -> 0x00.toByte() to (0x04 + (ch - 'a')).toByte()
        in 'A'..'Z' -> MOD_SHIFT     to (0x04 + (ch - 'A')).toByte()
        in '1'..'9' -> 0x00.toByte() to (0x1E + (ch - '1')).toByte()
        '0'  -> 0x00.toByte() to 0x27.toByte()
        '\n' -> 0x00.toByte() to 0x28.toByte()
        '\t' -> 0x00.toByte() to 0x2B.toByte()
        ' '  -> 0x00.toByte() to 0x2C.toByte()
        '-'  -> 0x00.toByte() to 0x2D.toByte()
        '_'  -> MOD_SHIFT     to 0x2D.toByte()
        '='  -> 0x00.toByte() to 0x2E.toByte()
        '+'  -> MOD_SHIFT     to 0x2E.toByte()
        '['  -> 0x00.toByte() to 0x2F.toByte()
        '{'  -> MOD_SHIFT     to 0x2F.toByte()
        ']'  -> 0x00.toByte() to 0x30.toByte()
        '}'  -> MOD_SHIFT     to 0x30.toByte()
        '\\' -> 0x00.toByte() to 0x31.toByte()
        '|'  -> MOD_SHIFT     to 0x31.toByte()
        ';'  -> 0x00.toByte() to 0x33.toByte()
        ':'  -> MOD_SHIFT     to 0x33.toByte()
        '\'' -> 0x00.toByte() to 0x34.toByte()
        '"'  -> MOD_SHIFT     to 0x34.toByte()
        '`'  -> 0x00.toByte() to 0x35.toByte()
        '~'  -> MOD_SHIFT     to 0x35.toByte()
        ','  -> 0x00.toByte() to 0x36.toByte()
        '<'  -> MOD_SHIFT     to 0x36.toByte()
        '.'  -> 0x00.toByte() to 0x37.toByte()
        '>'  -> MOD_SHIFT     to 0x37.toByte()
        '/'  -> 0x00.toByte() to 0x38.toByte()
        '?'  -> MOD_SHIFT     to 0x38.toByte()
        '!'  -> MOD_SHIFT     to 0x1E.toByte()
        '@'  -> MOD_SHIFT     to 0x1F.toByte()
        '#'  -> MOD_SHIFT     to 0x20.toByte()
        '$'  -> MOD_SHIFT     to 0x21.toByte()
        '%'  -> MOD_SHIFT     to 0x22.toByte()
        '^'  -> MOD_SHIFT     to 0x23.toByte()
        '&'  -> MOD_SHIFT     to 0x24.toByte()
        '*'  -> MOD_SHIFT     to 0x25.toByte()
        '('  -> MOD_SHIFT     to 0x26.toByte()
        ')'  -> MOD_SHIFT     to 0x27.toByte()
        else -> null
    }
}
