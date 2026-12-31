package com.riaddeveloper.isolatedbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Centralized Vault UI styling, dynamic accent themes, smooth micro-animations,
 * and custom rounded dark dialogs/bottom-sheets (replacing stock AlertDialogs).
 */
object VaultTheme {

    enum class Accent(val id: String, val label: String, val color: Int, val dimColor: Int) {
        TEAL("teal", "Teal Vault", 0xFF48F5E2.toInt(), 0x2648F5E2),
        VIOLET("violet", "Cyber Violet", 0xFFA78BFA.toInt(), 0x26A78BFA),
        EMERALD("emerald", "Emerald Matrix", 0xFF4ADE80.toInt(), 0x264ADE80),
        CRIMSON("crimson", "Crimson Ops", 0xFFFF5C6C.toInt(), 0x26FF5C6C),
        AMBER("amber", "Amber Gold", 0xFFFBBF24.toInt(), 0x26FBBF24);

        companion object {
            fun fromId(id: String): Accent = values().firstOrNull { it.id == id } ?: TEAL
        }
    }

    const val BG = 0xFF0D0F14.toInt()
    const val SURFACE = 0xFF161922.toInt()
    const val SURFACE_LIGHT = 0xFF202532.toInt()
    const val SURFACE_ELEVATED = 0xFF272D3D.toInt()
    const val BORDER = 0xFF2E3548.toInt()
    const val TEXT = 0xFFF2F5F9.toInt()
    const val TEXT_DIM = 0xFF8E99AA.toInt()
    const val DANGER = 0xFFFF5C6C.toInt()
    const val WARNING = 0xFFFFB74D.toInt()
    const val SUCCESS = 0xFF4ADE80.toInt()

    var currentAccent: Accent = Accent.TEAL

    fun accentColor(): Int = currentAccent.color
    fun accentDim(): Int = currentAccent.dimColor

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpF(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    fun roundedBg(
        ctx: Context,
        fillColor: Int = SURFACE_LIGHT,
        radiusDp: Int = 14,
        strokeColor: Int = 0,
        strokeWidthDp: Int = 1
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(ctx, radiusDp.toFloat())
        setColor(fillColor)
        if (strokeColor != 0) setStroke(dp(ctx, strokeWidthDp), strokeColor)
    }

    fun rippleRoundedBg(
        ctx: Context,
        fillColor: Int = SURFACE_LIGHT,
        radiusDp: Int = 14,
        strokeColor: Int = 0,
        strokeWidthDp: Int = 1
    ): RippleDrawable {
        val content = roundedBg(ctx, fillColor, radiusDp, strokeColor, strokeWidthDp)
        val mask = roundedBg(ctx, Color.WHITE, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask)
    }

    fun sheetBg(ctx: Context): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        val r = dpF(ctx, 24f)
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setColor(SURFACE)
        setStroke(dp(ctx, 1), BORDER)
    }

    fun pillDrawable(ctx: Context, fillColor: Int, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(ctx, 999f)
            setColor(fillColor)
            if (strokeColor != 0) setStroke(dp(ctx, 1), strokeColor)
        }

    /**
     * Adds smooth tactile press-scale bounce to any clickable view.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun View.attachBounce(scaleDown: Float = 0.94f) {
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(scaleDown).scaleY(scaleDown)
                        .setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(180).setInterpolator(OvershootInterpolator(2f)).start()
                }
            }
            false
        }
    }

    fun View.animateEntrance(delayMs: Long = 0L, slideDp: Int = 18) {
        alpha = 0f
        translationY = dpF(context, slideDp.toFloat())
        animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    fun View.shakeError() {
        val d = dpF(context, 8f)
        animate().translationX(-d).setDuration(45).withEndAction {
            animate().translationX(d).setDuration(45).withEndAction {
                animate().translationX(-d * 0.6f).setDuration(45).withEndAction {
                    animate().translationX(0f).setDuration(55).start()
                }.start()
            }.start()
        }.start()
    }

    fun styledInput(ctx: Context, hintText: String, initialText: String = "", singleLine: Boolean = true): EditText =
        EditText(ctx).apply {
            hint = hintText
            setText(initialText)
            if (initialText.isNotEmpty()) setSelection(initialText.length)
            isSingleLine = singleLine
            setTextColor(TEXT)
            setHintTextColor(TEXT_DIM)
            textSize = 14.5f
            background = roundedBg(ctx, SURFACE_ELEVATED, 12, BORDER, 1)
            setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
        }

    fun actionButton(
        ctx: Context,
        label: String,
        primary: Boolean = false,
        danger: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTypeface(typeface, Typeface.BOLD)
        val bgColor = when {
            danger -> 0x26FF5C6C
            primary -> accentColor()
            else -> SURFACE_ELEVATED
        }
        val txtColor = when {
            danger -> DANGER
            primary -> BG
            else -> TEXT
        }
        val stroke = if (danger) 0x55FF5C6C else if (primary) 0 else BORDER
        setTextColor(txtColor)
        background = rippleRoundedBg(ctx, bgColor, 12, stroke, 1)
        setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11))
        attachBounce()
        setOnClickListener { onClick() }
    }

    fun chipButton(
        ctx: Context,
        label: String,
        selected: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        if (selected) setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (selected) BG else TEXT)
        background = rippleRoundedBg(
            ctx,
            if (selected) accentColor() else SURFACE_ELEVATED,
            999,
            if (selected) 0 else BORDER,
            1
        )
        setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7))
        attachBounce()
        setOnClickListener { onClick() }
    }

    /**
     * Creates a sleek animated bottom sheet dialog with handle bar, title, subtitle, and scrollable content.
     */
    fun showBottomSheet(
        activity: Activity,
        title: String,
        subtitle: String? = null,
        maxHeightFraction: Float = 0.85f,
        builder: (container: LinearLayout, dialog: Dialog) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.62f)
        }

        val backdrop = FrameLayout(activity).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dialog.dismiss() }
        }

        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = sheetBg(activity)
            setPadding(dp(activity, 18), dp(activity, 10), dp(activity, 18), dp(activity, 18))
            isClickable = true
            isFocusable = true
            val maxH = (activity.resources.displayMetrics.heightPixels * maxHeightFraction).toInt()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                // Constrain height softly via ScrollView below
                topMargin = activity.resources.displayMetrics.heightPixels - maxH
            }
        }

        // Drag handle
        sheet.addView(View(activity).apply {
            background = pillDrawable(activity, BORDER)
            layoutParams = LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(activity, 14)
            }
        })

        // Header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, if (subtitle != null) 4 else 12) }
        }
        header.addView(TextView(activity).apply {
            text = title
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(TEXT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(activity).apply {
            text = "✕"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(TEXT_DIM)
            background = rippleRoundedBg(activity, SURFACE_ELEVATED, 999)
            val sz = dp(activity, 32)
            layoutParams = LinearLayout.LayoutParams(sz, sz)
            attachBounce()
            setOnClickListener { dialog.dismiss() }
        })
        sheet.addView(header)

        if (!subtitle.isNullOrBlank()) {
            sheet.addView(TextView(activity).apply {
                text = subtitle
                textSize = 12.5f
                setTextColor(TEXT_DIM)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            })
        }

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        sheet.addView(scroll)
        backdrop.addView(sheet)
        dialog.setContentView(backdrop)

        builder(content, dialog)

        sheet.translationY = dpF(activity, 260f)
        sheet.alpha = 0f
        dialog.setOnShowListener {
            sheet.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(240)
                .setInterpolator(DecelerateInterpolator(1.8f))
                .start()
        }
        dialog.show()
        return dialog
    }

    /**
     * Centered, rounded, animated Vault modal dialog.
     */
    fun showCenterDialog(
        activity: Activity,
        title: String,
        subtitle: String? = null,
        builder: (container: LinearLayout, dialog: Dialog) -> Unit
    ): Dialog {
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.66f)
        }

        val backdrop = FrameLayout(activity).apply {
            setPadding(dp(activity, 22), dp(activity, 24), dp(activity, 22), dp(activity, 24))
            setOnClickListener { dialog.dismiss() }
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(activity, SURFACE, 22, BORDER, 1)
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        card.addView(TextView(activity).apply {
            text = title
            textSize = 18.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(TEXT)
        })
        if (!subtitle.isNullOrBlank()) {
            card.addView(TextView(activity).apply {
                text = subtitle
                textSize = 13f
                setTextColor(TEXT_DIM)
                setPadding(0, dp(activity, 4), 0, dp(activity, 12))
            })
        } else {
            card.addView(View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(1, dp(activity, 10))
            })
        }

        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        }
        card.addView(scroll)
        backdrop.addView(card)
        dialog.setContentView(backdrop)

        builder(content, dialog)

        card.scaleX = 0.92f
        card.scaleY = 0.92f
        card.alpha = 0f
        dialog.setOnShowListener {
            card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(200)
                .setInterpolator(OvershootInterpolator(1.3f))
                .start()
        }
        dialog.show()
        return dialog
    }
}
