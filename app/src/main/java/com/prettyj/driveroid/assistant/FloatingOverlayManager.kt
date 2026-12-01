package com.prettyj.driveroid.assistant

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prettyj.driveroid.R
import com.prettyj.driveroid.util.DriveroidLog

class FloatingOverlayManager(private val context: Context) {

    private val windowManager: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val layoutInflater: LayoutInflater =
        context.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater

    private val mainHandler = Handler(Looper.getMainLooper())

    private var collapsedView: View? = null
    private var expandedView: View? = null
    private var currentView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isShowing = false
    private var isExpanded = false
    private var lastX = 0f
    private var lastY = 0f
    private var initialX = 0f
    private var initialY = 0f
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var onStopListening: (() -> Unit)? = null

    private val TAG = "FloatingOverlayManager"

    fun hasOverlayPermission(): Boolean {
        return try {
            Settings.canDrawOverlays(context)
        } catch (e: Exception) {
            DriveroidLog.w(TAG, "Error checking overlay permission: ${e.message}")
            false
        }
    }

    fun requestOverlayPermission(): Intent {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        intent.data = android.net.Uri.parse("package:${context.packageName}")
        return intent
    }

    companion object {
        /** Creates an intent to open the overlay permission settings for this app's package. */
        fun requestOverlayPermissionIntent(context: Context): Intent {
            return Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
            }
        }
    }

    fun show(showStopListening: Boolean = true, stopCallback: (() -> Unit)? = null) {
        if (isShowing) {
            DriveroidLog.d(TAG, "Overlay already showing, skipping")
            return
        }
        if (!hasOverlayPermission()) {
            DriveroidLog.w(TAG, "Cannot show overlay: SYSTEM_ALERT_WINDOW permission not granted")
            return
        }

        onStopListening = stopCallback
        createCollapsedView(showStopListening)
        addView(collapsedView!!)

        isShowing = true
        isExpanded = false

        DriveroidLog.i(TAG, "Overlay created (collapsed)")
    }

    fun expand() {
        if (!isShowing || isExpanded) {
            DriveroidLog.d(TAG, "Cannot expand: showing=$isShowing, expanded=$isExpanded")
            return
        }

        removeView()
        createExpandedView()
        addView(expandedView!!)

        isExpanded = true

        DriveroidLog.i(TAG, "Overlay expanded")
    }

    fun collapse() {
        if (!isShowing || !isExpanded) {
            DriveroidLog.d(TAG, "Cannot collapse: showing=$isShowing, expanded=$isExpanded")
            return
        }

        removeView()
        createCollapsedView(true, onStopListening)
        addView(collapsedView!!)

        isExpanded = false

        DriveroidLog.i(TAG, "Overlay collapsed")
    }

    fun remove() {
        if (!isShowing) {
            DriveroidLog.d(TAG, "Overlay not showing, nothing to remove")
            return
        }

        removeView()
        collapsedView = null
        expandedView = null
        currentView = null
        isShowing = false
        isExpanded = false
        onStopListening = null

        DriveroidLog.i(TAG, "Overlay removed")
    }

    fun updateStatus(status: String?) {
        if (!isExpanded) return
        val statusView = expandedView?.findViewById<TextView>(R.id.overlay_status)
        if (status != null) {
            statusView?.text = status
        }
    }

    fun updateListeningIndicator(listening: Boolean) {
        if (!isShowing || isExpanded) return
        val indicator = collapsedView?.findViewById<View>(R.id.overlay_listening_indicator)
        val mic = collapsedView?.findViewById<ImageView>(R.id.overlay_listening_mic)
        if (listening) {
            indicator?.visibility = View.VISIBLE
            mic?.visibility = View.GONE
        } else {
            indicator?.visibility = View.GONE
            mic?.visibility = View.VISIBLE
        }
    }

    private fun createCollapsedView(showStopButton: Boolean, stopCallback: (() -> Unit)? = null) {
        collapsedView = layoutInflater.inflate(R.layout.layout_overlay_collapsed, null)

        val container = collapsedView?.findViewById<FrameLayout>(R.id.overlay_collapsed_container)
        container?.setOnTouchListener { _, event ->
            onTouchCollapsed(event)
        }

        collapsedView?.setOnClickListener {
            if (!isExpanded) {
                expand()
            }
        }
    }

    private fun createExpandedView() {
        expandedView = layoutInflater.inflate(R.layout.layout_overlay_expanded, null)

        val collapseBtn = expandedView?.findViewById<android.widget.ImageButton>(R.id.overlay_collapse_btn)
        collapseBtn?.setOnClickListener {
            collapse()
        }

        val stopBtn = expandedView?.findViewById<Button>(R.id.overlay_stop_btn)
        stopBtn?.setOnClickListener {
            collapse()
            onStopListening?.invoke()
        }
    }

    private fun addView(view: View) {
        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        )

        layoutParams!!.gravity = Gravity.TOP or Gravity.START
        layoutParams!!.x = lastX.toInt()
        layoutParams!!.y = lastY.toInt()

        windowManager.addView(view, layoutParams!!)
        currentView = view
    }

    private fun removeView() {
        currentView?.let { view ->
            windowManager.removeViewImmediate(view)
        }
        currentView = null
    }

    private fun onTouchCollapsed(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                initialX = layoutParams?.x?.toFloat() ?: 0f
                initialY = layoutParams?.y?.toFloat() ?: 0f
                initialTouchX = event.rawX
                initialTouchY = event.rawY
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - initialTouchX
                val dy = event.rawY - initialTouchY
                lastX = initialX + dx
                lastY = initialY + dy
                updatePosition()
                DriveroidLog.d(TAG, "Drag position updated: x=$lastX, y=$lastY")
                return true
            }
            MotionEvent.ACTION_UP -> {
                DriveroidLog.d(TAG, "Drag ended: x=$lastX, y=$lastY")
                return true
            }
        }
        return false
    }

    private fun updatePosition() {
        layoutParams?.let { params ->
            params.x = lastX.toInt()
            params.y = lastY.toInt()
            windowManager.updateViewLayout(currentView!!, params)
        }
    }
}