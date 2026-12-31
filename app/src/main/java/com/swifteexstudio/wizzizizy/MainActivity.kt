package com.swifteexstudio.wizzizizy

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private var radio: LanRadio? = null
    private lateinit var page: LinearLayout
    private lateinit var networkStatus: TextView
    private lateinit var peerCountText: TextView
    private lateinit var peersContainer: LinearLayout
    private lateinit var selectedPeerText: TextView
    private lateinit var nameInput: EditText
    private lateinit var talkButton: FrameLayout
    private lateinit var talkButtonTitle: TextView
    private lateinit var talkButtonSubtitle: TextView

    private var peers: List<LanRadio.Peer> = emptyList()
    private var selectedPeerId: String? = null
    private var isTalking = false

    private val preferences by lazy {
        getSharedPreferences("wizzizizy_settings", Context.MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 16, 32)
        window.navigationBarColor = Color.rgb(11, 16, 32)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContentView(buildScreen())

        radio = LanRadio(
            context = this,
            initialName = savedName(),
            onPeersUpdated = { found ->
                runOnUiThread {
                    peers = found
                    if (selectedPeerId == null || peers.none { it.id == selectedPeerId }) {
                        selectedPeerId = peers.firstOrNull()?.id
                    }
                    updatePeerList()
                }
            },
            onStatus = { status ->
                runOnUiThread {
                    if (!isTalking) networkStatus.text = status
                }
            }
        )
        radio?.start()

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
        }
    }

    private fun buildScreen(): View {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(Color.rgb(11, 16, 32))
        }

        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(28))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(11, 16, 32), Color.rgb(17, 23, 43), Color.rgb(21, 19, 47))
            )
        }
        scroll.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val logo = TextView(this).apply {
            text = "W"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(154, 113, 255), Color.rgb(92, 68, 207))
            ).apply { cornerRadius = dp(17).toFloat() }
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(54), dp(54)))

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brand.addView(text("Wizzizizy", 23f, Color.WHITE, true))
        brand.addView(text("LOCAL VOICE NETWORK", 10f, 0xFF9CA8C7.toInt(), true).apply {
            letterSpacing = 0.12f
        })
        header.addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val version = text("V1", 11f, 0xFFD9D0FF.toInt(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(8), dp(13), dp(8))
            background = rounded(0x337D68E8, 40f)
        }
        header.addView(version)
        page.addView(header)
        space(page, 30)

        page.addView(text("YOUR POCKET RADIO", 11f, 0xFF9D8BFF.toInt(), true).apply {
            letterSpacing = 0.18f
        })
        space(page, 7)
        page.addView(text("Talk, don't type.", 30f, Color.WHITE, true))
        space(page, 7)
        page.addView(text(
            "Instant voice between devices on the same Wi-Fi. No account. No server. Just press and speak.",
            14f, 0xFFAEB8D1.toInt(), false
        ))
        space(page, 22)

        val statusRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            background = rounded(0xFF17243A.toInt(), 18f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val statusDot = TextView(this).apply {
            text = "●"
            textSize = 12f
            setTextColor(0xFF5FE0B3.toInt())
        }
        statusRow.addView(statusDot)
        networkStatus = text("Starting local radio…", 12f, 0xFFD4DDF1.toInt(), true).apply {
            setPadding(dp(9), 0, 0, 0)
        }
        statusRow.addView(networkStatus, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusRow.addView(text("LAN", 10f, 0xFFA99AFF.toInt(), true))
        page.addView(statusRow)
        space(page, 18)

        val nameCard = card()
        nameCard.addView(text("YOUR RADIO NAME", 10f, 0xFF9D8BFF.toInt(), true).apply {
            letterSpacing = 0.12f
        })
        space(nameCard, 10)
        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nameInput = EditText(this).apply {
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF7885A3.toInt())
            hint = "Give your radio a name"
            setPadding(dp(14), 0, dp(10), 0)
            background = rounded(0xFF111A30.toInt(), 14f)
            setText(savedName())
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        nameRow.addView(nameInput, LinearLayout.LayoutParams(0, dp(48), 1f))
        val save = text("SAVE", 11f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = rounded(0xFF6552C8.toInt(), 14f)
            setPadding(dp(17), 0, dp(17), 0)
            setOnClickListener { saveName() }
        }
        val saveParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
        saveParams.leftMargin = dp(9)
        nameRow.addView(save, saveParams)
        nameCard.addView(nameRow)
        page.addView(nameCard)
        space(page, 16)

        val peersCard = card()
        val peersHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        peersHeader.addView(text("NEARBY RADIOS", 11f, 0xFFE8EAF5.toInt(), true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        peerCountText = text("SCANNING", 10f, 0xFF9D8BFF.toInt(), true)
        peersHeader.addView(peerCountText)
        peersCard.addView(peersHeader)
        space(peersCard, 5)
        peersCard.addView(text(
            "Devices appear here automatically when they're on this Wi-Fi.",
            12f, 0xFF929EBB.toInt(), false
        ))
        space(peersCard, 14)
        peersContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        peersCard.addView(peersContainer)
        page.addView(peersCard)
        space(page, 16)

        val talkCard = card()
        talkCard.addView(text("PUSH TO TALK", 11f, 0xFF9D8BFF.toInt(), true).apply {
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        })
        space(talkCard, 6)
        selectedPeerText = text("Choose a nearby radio", 13f, 0xFFB9C3D9.toInt(), false).apply {
            gravity = Gravity.CENTER
        }
        talkCard.addView(selectedPeerText)
        space(talkCard, 20)

        talkButton = FrameLayout(this).apply {
            background = talkBackground(false)
            isClickable = true
            isFocusable = true
            contentDescription = "Press and hold to talk"
        }
        val buttonContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        talkButtonTitle = text("HOLD TO", 22f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }
        talkButtonSubtitle = text("TALK", 22f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }
        buttonContent.addView(talkButtonTitle)
        buttonContent.addView(talkButtonSubtitle)
        talkButton.addView(buttonContent, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val talkParams = LinearLayout.LayoutParams(dp(190), dp(190))
        talkParams.gravity = Gravity.CENTER_HORIZONTAL
        talkCard.addView(talkButton, talkParams)

        talkButton.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    beginTalking()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    endTalking()
                    true
                }
                else -> true
            }
        }

        space(talkCard, 18)
        talkCard.addView(text(
            "Release to stop. Keep this screen open while using Wizzizizy.",
            12f, 0xFF929EBB.toInt(), false
        ).apply { gravity = Gravity.CENTER })
        page.addView(talkCard)
        space(page, 18)

        page.addView(text("HOW TO CONNECT", 11f, 0xFF9D8BFF.toInt(), true).apply {
            letterSpacing = 0.12f
        })
        space(page, 9)
        page.addView(text(
            "1. Install Wizzizizy on both phones.\n2. Connect both to the same Wi-Fi network.\n3. Select the other radio when it appears.\n4. Hold the talk button, speak, then release.",
            13f, 0xFFAEB8D1.toInt(), false
        ))
        space(page, 18)
        page.addView(text(
            "WIZZIZIZY V1.0  •  VOICE STAYS ON YOUR LOCAL NETWORK",
            9f, 0xFF64708F.toInt(), true
        ).apply { gravity = Gravity.CENTER; letterSpacing = 0.06f })

        updatePeerList()
        return scroll
    }

    private fun beginTalking() {
        val peer = peers.firstOrNull { it.id == selectedPeerId }
        if (peer == null) {
            Toast.makeText(this, "Waiting for another radio on this Wi-Fi", Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Allow microphone access to talk", Toast.LENGTH_SHORT).show()
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
            return
        }
        if (radio?.startTalking(peer) == true) {
            isTalking = true
            talkButton.background = talkBackground(true)
            talkButtonTitle.text = "LIVE TO"
            talkButtonSubtitle.text = peer.name.uppercase().take(12)
            networkStatus.text = "Transmitting to " + peer.name
            talkButton.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun endTalking() {
        if (isTalking) {
            radio?.stopTalking()
            isTalking = false
            talkButton.background = talkBackground(false)
            talkButtonTitle.text = "HOLD TO"
            talkButtonSubtitle.text = "TALK"
            networkStatus.text = if (peers.isEmpty()) "Searching for nearby radios…" else "Local radio ready"
        }
    }

    private fun updatePeerList() {
        if (!::peersContainer.isInitialized) return
        peersContainer.removeAllViews()
        peerCountText.text = if (peers.isEmpty()) "0 FOUND" else peers.size.toString() + " FOUND"

        if (peers.isEmpty()) {
            peersContainer.addView(text(
                "No radios found yet. Make sure the other phone is open and connected to this Wi-Fi.",
                12f, 0xFF8996B4.toInt(), false
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(18), dp(12), dp(18))
                background = rounded(0xFF111A30.toInt(), 14f)
            })
            selectedPeerText.text = "Waiting for another radio"
            return
        }

        val selected = peers.firstOrNull { it.id == selectedPeerId }
        selectedPeerText.text = if (selected == null) "Choose a nearby radio" else "Talking to " + selected.name

        peers.forEach { peer ->
            val isSelected = peer.id == selectedPeerId
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = rounded(
                    if (isSelected) 0xFF29234D.toInt() else 0xFF111A30.toInt(),
                    15f
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedPeerId = peer.id
                    updatePeerList()
                }
            }
            val avatar = TextView(this).apply {
                text = peer.name.take(1).uppercase()
                gravity = Gravity.CENTER
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = rounded(0xFF6856C9.toInt(), 13f)
            }
            row.addView(avatar, LinearLayout.LayoutParams(dp(40), dp(40)))

            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(11), 0, dp(6), 0)
            }
            details.addView(text(peer.name, 14f, Color.WHITE, true))
            details.addView(text(peer.address.hostAddress ?: "Local device", 10f, 0xFF929EBB.toInt(), false))
            row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val tag = text(if (isSelected) "SELECTED" else "SELECT", 9f,
                if (isSelected) 0xFFC9BCFF.toInt() else 0xFF9AA6C2.toInt(), true)
            row.addView(tag)
            peersContainer.addView(row)
            val params = row.layoutParams as LinearLayout.LayoutParams
            params.bottomMargin = dp(8)
            row.layoutParams = params
        }
    }

    private fun saveName() {
        val clean = nameInput.text.toString().trim().replace("|", " ").take(20)
        val finalName = clean.ifBlank { "Wizzizizy Radio" }
        preferences.edit().putString("radio_name", finalName).apply()
        nameInput.setText(finalName)
        radio?.setDisplayName(finalName)
        Toast.makeText(this, "Radio name saved", Toast.LENGTH_SHORT).show()
    }

    private fun savedName(): String =
        preferences.getString("radio_name", null)?.takeIf { it.isNotBlank() } ?: "Wizzizizy Radio"

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(0xFF1A2239.toInt(), 21f)
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun space(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(radiusDp.toInt()).toFloat()
        }

    private fun talkBackground(active: Boolean): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (active) intArrayOf(0xFFFF6B82.toInt(), 0xFFCE345F.toInt())
            else intArrayOf(0xFF9274FF.toInt(), 0xFF5743C8.toInt())
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(5), if (active) 0x44FFFFFF else 0x557E72FF)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Microphone ready. Pick a radio and hold to talk.", Toast.LENGTH_LONG).show()
        } else if (requestCode == REQUEST_AUDIO) {
            Toast.makeText(this, "You can discover radios, but microphone access is needed to speak.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onPause() {
        endTalking()
        super.onPause()
    }

    override fun onDestroy() {
        radio?.shutdown()
        radio = null
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_AUDIO = 42
    }
}
