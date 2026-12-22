package com.example.miboxremote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var remote: BluetoothHidRemote
    private lateinit var statusText: TextView
    private lateinit var dotView: View
    private lateinit var connectBtn: Button

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingRelease: Runnable? = null
    private var activeDownTime = 0L

    private val bgColor = Color.parseColor("#0F1115")
    private val cardColor = Color.parseColor("#1D2129")
    private val cardPressed = Color.parseColor("#323947")
    private val ringColor = Color.parseColor("#191D24")
    private val accentRed = Color.parseColor("#D94B43")
    private val accentRedPressed = Color.parseColor("#B53932")
    private val accentBlue = Color.parseColor("#2B6CE6")
    private val accentBluePressed = Color.parseColor("#1F54B8")
    private val textPrimary = Color.parseColor("#F1F3F6")
    private val textMuted = Color.parseColor("#9BA3B4")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        remote = BluetoothHidRemote(this) { status, deviceName ->
            updateStatusUi(status, deviceName)
        }

        setContentView(buildUi())
        ensurePermissionsAndStart()
    }

    override fun onResume() {
        super.onResume()
        if (remote.hasPermissions() && remote.adapter?.isEnabled == true) {
            remote.start()
        }
    }

    override fun onDestroy() {
        pendingRelease?.let { mainHandler.removeCallbacks(it) }
        remote.stop()
        super.onDestroy()
    }

    private fun ensurePermissionsAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val missing = mutableListOf<String>()
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
            if (missing.isNotEmpty()) {
                requestPermissions(missing.toTypedArray(), REQ_BT_PERMS)
                return
            }
        }
        val bt = remote.adapter
        if (bt != null && !bt.isEnabled) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ENABLE)
            return
        }
        remote.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BT_PERMS) {
            if (remote.hasPermissions()) {
                ensurePermissionsAndStart()
            } else {
                updateStatusUi("Bluetooth permission denied", null)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BT_ENABLE && resultCode == RESULT_OK) {
            remote.start()
        }
    }

    private fun updateStatusUi(status: String, deviceName: String?) {
        val label = if (deviceName != null) "$status · $deviceName" else status
        statusText.text = label
        val connected = remote.isConnected
        dotView.background = circleDrawable(if (connected) Color.parseColor("#35C759") else Color.parseColor("#F59E0B"))
        connectBtn.text = if (connected) "Disconnect" else "Connect"
    }

    @SuppressLint("MissingPermission")
    private fun makeDiscoverable() {
        if (!remote.hasPermissions()) {
            ensurePermissionsAndStart()
            return
        }
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        }
        startActivity(intent)
        Toast.makeText(
            this,
            "On Mi Box: Settings → Remotes & Accessories → Add accessory → select this phone",
            Toast.LENGTH_LONG
        ).show()
    }

    @SuppressLint("MissingPermission")
    private fun showDevicePicker() {
        if (remote.isConnected) {
            remote.disconnect()
            return
        }
        if (!remote.hasPermissions()) {
            ensurePermissionsAndStart()
            return
        }
        val bonded = remote.getBondedDevices()
        if (bonded.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No Paired Devices")
                .setMessage("Tap Discoverable first, then pair this phone from your Mi Box Bluetooth menu.")
                .setPositiveButton("Discoverable") { _, _ -> makeDiscoverable() }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        val labels = bonded.map { dev ->
            val n = try { dev.name } catch (_: SecurityException) { null }
            if (n.isNullOrBlank()) dev.address else "$n (${dev.address})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Select Mi Box")
            .setItems(labels) { _, idx -> remote.connect(bonded[idx]) }
            .setNeutralButton("Discoverable") { _, _ -> makeDiscoverable() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachHidKey(view: View, usage: Int) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pendingRelease?.let {
                        mainHandler.removeCallbacks(it)
                        pendingRelease = null
                    }
                    v.isPressed = true
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    activeDownTime = SystemClock.uptimeMillis()
                    if (!remote.sendConsumerPress(usage) && !remote.isConnected) {
                        Toast.makeText(this, "Not connected — tap Connect or Discoverable", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    val elapsed = SystemClock.uptimeMillis() - activeDownTime
                    val delay = (45L - elapsed).coerceAtLeast(0L)
                    val release = Runnable {
                        remote.sendConsumerRelease()
                        pendingRelease = null
                    }
                    pendingRelease = release
                    if (delay == 0L) release.run() else mainHandler.postDelayed(release, delay)
                    true
                }
                else -> false
            }
        }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        // Respect status bar, navigation bar & soft keyboard (Android 15 edge-to-edge)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(dp(16) + sys.left, dp(10) + sys.top, dp(16) + sys.right, dp(10) + sys.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    dp(16) + insets.systemWindowInsetLeft,
                    dp(10) + insets.systemWindowInsetTop,
                    dp(16) + insets.systemWindowInsetRight,
                    dp(10) + insets.systemWindowInsetBottom
                )
            }
            insets
        }

        // --- Status header ---
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundDrawable(cardColor, dp(16))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dotView = View(this).apply {
            background = circleDrawable(Color.parseColor("#F59E0B"))
        }
        statusRow.addView(dotView, LinearLayout.LayoutParams(dp(10), dp(10)).apply {
            marginEnd = dp(8)
        })
        statusText = TextView(this).apply {
            text = "Initializing…"
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        statusRow.addView(statusText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        statusCard.addView(statusRow)

        val btBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val discBtn = makeActionBtn("Discoverable", accentBlue, accentBluePressed) {
            makeDiscoverable()
        }
        connectBtn = makeActionBtn("Connect", Color.parseColor("#2A303C"), cardPressed) {
            showDevicePicker()
        }
        btBtns.addView(discBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) })
        btBtns.addView(connectBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(6) })
        statusCard.addView(btBtns)

        root.addView(statusCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // --- Scrollable remote controls ---
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Top row: Power | Search | Settings
        val topRow = rowLayout(topMargin = dp(4), bottomMargin = dp(18))
        topRow.addView(makeHidBtn("⏻", "Power", HidDescriptors.KEY_POWER, accentRed, accentRedPressed, dp(64)), weightLp(margin = dp(6)))
        topRow.addView(makeHidBtn("⌕", "Search", HidDescriptors.KEY_SEARCH, cardColor, cardPressed, dp(64)), weightLp(margin = dp(6)))
        topRow.addView(makeHidBtn("⚙", "Settings", HidDescriptors.KEY_SETTINGS, cardColor, cardPressed, dp(64)), weightLp(margin = dp(6)))
        body.addView(topRow)

        // Hero Circular D-Pad (Mi Box style)
        body.addView(buildDpad(), LinearLayout.LayoutParams(dp(248), dp(248)).apply {
            bottomMargin = dp(20)
        })

        // Nav row: Back | Home | Apps | Menu
        val navRow = rowLayout(bottomMargin = dp(14))
        navRow.addView(makeHidBtn("←", "Back", HidDescriptors.KEY_BACK, cardColor, cardPressed, dp(62)), weightLp(margin = dp(4)))
        navRow.addView(makeHidBtn("◯", "Home", HidDescriptors.KEY_HOME, cardColor, cardPressed, dp(62)), weightLp(margin = dp(4)))
        navRow.addView(makeHidBtn("⊞", "Apps", HidDescriptors.KEY_ALL_APPS, cardColor, cardPressed, dp(62)), weightLp(margin = dp(4)))
        navRow.addView(makeHidBtn("≡", "Menu", HidDescriptors.KEY_MENU, cardColor, cardPressed, dp(62)), weightLp(margin = dp(4)))
        body.addView(navRow)

        // Volume row: Vol- | Mute | Vol+
        val volRow = rowLayout(bottomMargin = dp(14))
        volRow.addView(makeHidBtn("−", "Vol −", HidDescriptors.KEY_VOL_DOWN, cardColor, cardPressed, dp(60)), weightLp(margin = dp(5)))
        volRow.addView(makeHidBtn("🔇", "Mute", HidDescriptors.KEY_MUTE, cardColor, cardPressed, dp(60)), weightLp(margin = dp(5)))
        volRow.addView(makeHidBtn("+", "Vol +", HidDescriptors.KEY_VOL_UP, cardColor, cardPressed, dp(60)), weightLp(margin = dp(5)))
        body.addView(volRow)

        // Media row: Prev | Rew | Play/Pause | FF | Next
        val mediaRow = rowLayout(bottomMargin = dp(14))
        mediaRow.addView(makeHidIconBtn("⏮", HidDescriptors.KEY_PREV, dp(48)), weightLp(margin = dp(3)))
        mediaRow.addView(makeHidIconBtn("⏪", HidDescriptors.KEY_REWIND, dp(48)), weightLp(margin = dp(3)))
        mediaRow.addView(makeHidIconBtn("⏯", HidDescriptors.KEY_PLAY_PAUSE, dp(48)), weightLp(margin = dp(3)))
        mediaRow.addView(makeHidIconBtn("⏩", HidDescriptors.KEY_FAST_FWD, dp(48)), weightLp(margin = dp(3)))
        mediaRow.addView(makeHidIconBtn("⏭", HidDescriptors.KEY_NEXT, dp(48)), weightLp(margin = dp(3)))
        body.addView(mediaRow)

        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // --- Bottom keyboard input bar (Report ID 1) ---
        val kbRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundDrawable(cardColor, dp(16))
            setPadding(dp(10), dp(6), dp(8), dp(6))
        }
        val input = EditText(this).apply {
            hint = "Type to Mi Box…"
            setHintTextColor(textMuted)
            setTextColor(textPrimary)
            background = null
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val txt = text.toString()
                    if (txt.isNotEmpty()) {
                        remote.sendText(txt)
                        setText("")
                    }
                    true
                } else false
            }
        }
        val bkspBtn = makeActionBtn("⌫", Color.parseColor("#2A303C"), cardPressed) {
            remote.sendKeyboardKey(0, HidDescriptors.KB_BACKSPACE)
        }
        val enterBtn = makeActionBtn("↵", Color.parseColor("#2A303C"), cardPressed) {
            remote.sendKeyboardKey(0, HidDescriptors.KB_ENTER)
        }
        val sendBtn = makeActionBtn("Send", accentBlue, accentBluePressed) {
            val txt = input.text.toString()
            if (txt.isNotEmpty()) {
                remote.sendText(txt)
                input.setText("")
            }
        }
        kbRow.addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        kbRow.addView(bkspBtn, LinearLayout.LayoutParams(dp(42), dp(38)).apply { marginStart = dp(4) })
        kbRow.addView(enterBtn, LinearLayout.LayoutParams(dp(42), dp(38)).apply { marginStart = dp(4) })
        kbRow.addView(sendBtn, LinearLayout.LayoutParams(dp(60), dp(38)).apply { marginStart = dp(4) })

        root.addView(kbRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        return root
    }

    private fun buildDpad(): View {
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ringColor)
                setStroke(dp(2), Color.parseColor("#2B313D"))
            }
        }

        val up = makeDpadArrow("▲", HidDescriptors.KEY_UP)
        val down = makeDpadArrow("▼", HidDescriptors.KEY_DOWN)
        val left = makeDpadArrow("◀", HidDescriptors.KEY_LEFT)
        val right = makeDpadArrow("▶", HidDescriptors.KEY_RIGHT)

        val ok = TextView(this).apply {
            text = "OK"
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), circleDrawable(cardPressed))
                addState(intArrayOf(), circleDrawable(Color.parseColor("#2A303D")))
            }
        }
        attachHidKey(ok, HidDescriptors.KEY_OK)

        val arrowSize = dp(68)
        frame.addView(up, FrameLayout.LayoutParams(arrowSize, arrowSize, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(8) })
        frame.addView(down, FrameLayout.LayoutParams(arrowSize, arrowSize, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(8) })
        frame.addView(left, FrameLayout.LayoutParams(arrowSize, arrowSize, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(8) })
        frame.addView(right, FrameLayout.LayoutParams(arrowSize, arrowSize, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(8) })
        frame.addView(ok, FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER))
        return frame
    }

    private fun makeDpadArrow(symbol: String, usage: Int): View {
        return TextView(this).apply {
            text = symbol
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), circleDrawable(cardPressed))
                addState(intArrayOf(), circleDrawable(Color.TRANSPARENT))
            }
        }.also { attachHidKey(it, usage) }
    }

    private fun makeHidBtn(
        symbol: String,
        caption: String,
        usage: Int,
        normalColor: Int,
        pressedColor: Int,
        heightPx: Int
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = heightPx
            background = selectorRound(normalColor, pressedColor, dp(16))
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        val icon = TextView(this).apply {
            text = symbol
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            gravity = Gravity.CENTER
        }
        val label = TextView(this).apply {
            text = caption
            setTextColor(if (normalColor == accentRed) Color.parseColor("#FFE4E2") else textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
        }
        box.addView(icon)
        box.addView(label)
        attachHidKey(box, usage)
        return box
    }

    private fun makeHidIconBtn(symbol: String, usage: Int, heightPx: Int): View {
        return TextView(this).apply {
            text = symbol
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            minimumHeight = heightPx
            background = selectorRound(cardColor, cardPressed, dp(14))
        }.also { attachHidKey(it, usage) }
    }

    private fun makeActionBtn(label: String, normalColor: Int, pressedColor: Int, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = selectorRound(normalColor, pressedColor, dp(12))
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener { onClick() }
        }
    }

    private fun rowLayout(topMargin: Int = 0, bottomMargin: Int = 0): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                this.topMargin = topMargin
                this.bottomMargin = bottomMargin
            }
        }
    }

    private fun weightLp(margin: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = margin
            marginEnd = margin
        }
    }

    private fun roundDrawable(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius.toFloat()
            setColor(color)
        }

    private fun circleDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

    private fun selectorRound(normal: Int, pressed: Int, radius: Int): StateListDrawable =
        StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), roundDrawable(pressed, radius))
            addState(intArrayOf(), roundDrawable(normal, radius))
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        private const val REQ_BT_PERMS = 100
        private const val REQ_BT_ENABLE = 101
    }
}
