package de.lukaspieper.gcam

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.VideoView
import de.lukaspieper.gcam.services.R
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Receives the review intent of the camera app.
 *
 * - Device unlocked: forwards to the default gallery app.
 * - Device locked and the camera passes the media captured in this locked session: shows exactly
 *   those in a minimal built-in viewer above the lock screen. Gallery apps usually do not show
 *   above the lock screen, starting one only makes the lock screen flicker.
 * - Device locked otherwise: asks for the unlock first, then forwards to the gallery app.
 */
class PreviewRedirectActivity : Activity() {

    private class Item(val uri: Uri, val isVideo: Boolean)

    private val handler = Handler(Looper.getMainLooper())
    private var items: List<Item> = emptyList()
    private var index = 0
    private var loadGeneration = 0
    private var screenOffReceiver: BroadcastReceiver? = null

    private lateinit var imageView: ZoomImageView
    private lateinit var videoView: VideoView
    private lateinit var playOverlay: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var messageView: TextView
    private lateinit var counterView: TextView
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        val uri = intent.data
        val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        val locked = keyguardManager.isKeyguardLocked
        val secureIds =
            if (locked && uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                secureSessionIds(uri)
            } else {
                null
            }
        // the manifest theme is translucent for the plain redirect, the viewer wants a real one
        if (secureIds != null) setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)

        super.onCreate(savedInstanceState)
        Log.d(TAG, intent.toString())

        when {
            uri == null -> finish()

            secureIds != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                showSecureViewer(uri, secureIds)

            locked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> unlockThenOpenGallery(uri)

            else -> {
                openGallery(uri)
                finish()
            }
        }
    }

    override fun onDestroy() {
        screenOffReceiver?.let { unregisterReceiver(it) }
        screenOffReceiver = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Returns the media store ids captured in the current locked camera session, or null if the
     * intent is not a secure review of [uri]. Only these ids are ever shown above the lock screen.
     */
    private fun secureSessionIds(uri: Uri): LongArray? {
        if (callingPackage == null) return null
        if (!intent.getBooleanExtra(EXTRA_SECURE_MODE, false)) return null
        val ids = try {
            intent.getLongArrayExtra(EXTRA_SECURE_IDS)
        } catch (e: Exception) {
            null
        } ?: return null
        val mainId = uri.lastPathSegment?.toLongOrNull() ?: return null
        return if (ids.contains(mainId)) ids else null
    }

    private fun openGallery(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Log.e(TAG, "Could not open gallery", e)
        }
    }

    private fun unlockThenOpenGallery(uri: Uri) {
        val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            openGallery(uri)
            finish()
            return
        }
        keyguardManager.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    openGallery(uri)
                    finish()
                }

                override fun onDismissCancelled() {
                    // plain redirect: nothing to return to. viewer: just stay.
                    if (items.isEmpty()) finish()
                }

                override fun onDismissError() {
                    if (items.isEmpty()) finish()
                }
            }
        )
    }

    // region secure viewer

    private fun showSecureViewer(mainUri: Uri, ids: LongArray) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        setTranslucent(false)
        buildViewerLayout()

        // leave together with the camera when the screen turns off
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                finish()
            }
        }
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        screenOffReceiver = receiver

        val mainId = mainUri.lastPathSegment?.toLongOrNull()
        val mainIsVideo = isVideo(mainUri)
        // show the tapped one right away, the others need a media store lookup
        items = listOf(Item(mainUri, mainIsVideo))
        show(0)

        thread {
            val resolved = ids.sorted().mapNotNull { id ->
                if (id == mainId) Item(mainUri, mainIsVideo) else resolveItem(id)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || resolved.size <= 1) return@runOnUiThread
                val current = items[index].uri
                items = resolved
                index = max(0, resolved.indexOfFirst { it.uri == current })
                updateNavigation()
            }
        }
    }

    /** The intent type is not reliable for videos, so ask the provider and look at the uri. */
    private fun isVideo(uri: Uri): Boolean {
        val type = try {
            contentResolver.getType(uri)
        } catch (e: Exception) {
            null
        } ?: intent.type ?: ""
        return type.startsWith("video/") || uri.pathSegments.contains("video")
    }

    /** Looks up another item of the session. Needs the media permission, null without it. */
    private fun resolveItem(id: Long): Item? {
        val filesUri = ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
        return try {
            contentResolver.query(
                filesUri,
                arrayOf(MediaStore.Files.FileColumns.MIME_TYPE),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val mimeType = cursor.getString(0) ?: return null
                when {
                    mimeType.startsWith("video/") -> Item(
                        ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id),
                        true
                    )

                    mimeType.startsWith("image/") -> Item(
                        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                        false
                    )

                    else -> null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not resolve $id", e)
            null
        }
    }

    private fun buildViewerLayout() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        imageView = ZoomImageView(this)
        imageView.onSwipe = { direction -> show(index + direction) }
        root.addView(imageView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        videoView = VideoView(this)
        videoView.visibility = View.GONE
        // VideoView wants the focus in touch mode, which would swallow the first tap
        videoView.isFocusableInTouchMode = false
        videoView.setOnPreparedListener { videoView.seekTo(1) } // show the first frame
        videoView.setOnCompletionListener { playOverlay.visibility = View.VISIBLE }
        // no MediaController, its floating bar would cover the navigation of this viewer
        videoView.setOnClickListener {
            if (videoView.isPlaying) {
                videoView.pause()
                playOverlay.visibility = View.VISIBLE
            } else {
                videoView.start()
                playOverlay.visibility = View.GONE
            }
        }
        root.addView(
            videoView,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER)
        )

        playOverlay = TextView(this)
        playOverlay.text = "▶"
        playOverlay.textSize = 56f
        playOverlay.setTextColor(Color.WHITE)
        playOverlay.setShadowLayer(dp(6).toFloat(), 0f, 0f, Color.BLACK)
        playOverlay.alpha = 0.85f
        playOverlay.visibility = View.GONE
        root.addView(
            playOverlay,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER)
        )

        progressBar = ProgressBar(this)
        root.addView(
            progressBar,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER)
        )

        messageView = TextView(this)
        messageView.setTextColor(Color.WHITE)
        messageView.visibility = View.GONE
        root.addView(
            messageView,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER)
        )

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(0x99000000.toInt())

        fun barButton(text: CharSequence, onClick: () -> Unit): Button {
            val button = Button(this, null, android.R.attr.borderlessButtonStyle)
            button.text = text
            button.setTextColor(Color.WHITE)
            button.isAllCaps = false
            button.minWidth = dp(48)
            button.minimumWidth = dp(48)
            button.setOnClickListener { onClick() }
            return button
        }

        previousButton = barButton("‹") { show(index - 1) }
        previousButton.textSize = 24f
        nextButton = barButton("›") { show(index + 1) }
        nextButton.textSize = 24f
        counterView = TextView(this)
        counterView.setTextColor(Color.WHITE)
        counterView.gravity = Gravity.CENTER
        counterView.minWidth = dp(56)
        val openButton = barButton(getString(R.string.open_in_gallery)) {
            unlockThenOpenGallery(items[index].uri)
        }

        bar.addView(previousButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        bar.addView(counterView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        bar.addView(nextButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        bar.addView(View(this), LinearLayout.LayoutParams(0, 0, 1f))
        bar.addView(openButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        root.addView(
            bar,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                bar.setPadding(dp(8) + bars.left, dp(4), dp(8) + bars.right, dp(4) + bars.bottom)
                insets
            }
        }

        setContentView(root)
    }

    private fun updateNavigation() {
        counterView.text = getString(R.string.position, index + 1, items.size)
        val multiple = items.size > 1
        previousButton.visibility = if (multiple) View.VISIBLE else View.INVISIBLE
        nextButton.visibility = if (multiple) View.VISIBLE else View.INVISIBLE
        previousButton.isEnabled = index > 0
        previousButton.alpha = if (index > 0) 1f else 0.3f
        nextButton.isEnabled = index < items.size - 1
        nextButton.alpha = if (index < items.size - 1) 1f else 0.3f
    }

    private fun show(newIndex: Int) {
        if (items.isEmpty() || newIndex !in items.indices) return
        index = newIndex
        val item = items[index]
        val generation = ++loadGeneration
        updateNavigation()
        messageView.visibility = View.GONE
        playOverlay.visibility = View.GONE
        videoView.stopPlayback()

        if (item.isVideo) {
            imageView.visibility = View.GONE
            imageView.setBitmap(null)
            progressBar.visibility = View.GONE
            videoView.visibility = View.VISIBLE
            playOverlay.visibility = View.VISIBLE
            videoView.setOnErrorListener { _, _, _ ->
                playOverlay.visibility = View.GONE
                showMessage()
                true
            }
            videoView.setVideoURI(item.uri)
        } else {
            videoView.visibility = View.GONE
            imageView.visibility = View.VISIBLE
            progressBar.visibility = View.VISIBLE
            loadImage(item, generation, 0)
        }
    }

    private fun showMessage() {
        progressBar.visibility = View.GONE
        messageView.setText(R.string.could_not_load)
        messageView.visibility = View.VISIBLE
    }

    /** A just captured photo can still be processing, so retry for a while. */
    private fun loadImage(item: Item, generation: Int, attempt: Int) {
        thread {
            val bitmap = try {
                decode(item.uri)
            } catch (e: Exception) {
                if (attempt == 0) Log.d(TAG, "Not readable yet: ${item.uri} ($e)")
                null
            }
            runOnUiThread {
                if (generation != loadGeneration || isFinishing || isDestroyed) {
                    return@runOnUiThread
                }
                when {
                    bitmap != null -> {
                        imageView.setBitmap(bitmap)
                        progressBar.visibility = View.GONE
                    }

                    attempt < MAX_LOAD_ATTEMPTS -> handler.postDelayed({
                        if (generation == loadGeneration) loadImage(item, generation, attempt + 1)
                    }, LOAD_RETRY_MILLIS)

                    else -> {
                        imageView.setBitmap(null)
                        showMessage()
                    }
                }
            }
        }
    }

    private fun decode(uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            var sampleSize = 1
            while (max(info.size.width, info.size.height) / sampleSize > MAX_BITMAP_EDGE) {
                sampleSize *= 2
            }
            decoder.setTargetSampleSize(sampleSize)
        }
    }

    // endregion

    private companion object {
        const val TAG = "PreviewRedirectActivity"

        // Sent by Google Camera when it was started above the lock screen.
        const val EXTRA_SECURE_MODE = "com.google.android.apps.photos.api.secure_mode"
        const val EXTRA_SECURE_IDS = "com.google.android.apps.photos.api.secure_mode_ids"

        const val MAX_BITMAP_EDGE = 4096
        const val MAX_LOAD_ATTEMPTS = 40
        const val LOAD_RETRY_MILLIS = 500L
    }
}
