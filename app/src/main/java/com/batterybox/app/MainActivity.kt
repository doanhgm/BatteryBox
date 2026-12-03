package com.batterybox.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity() {

    private val uiHandler = Handler(Looper.getMainLooper())
    private val dateFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private lateinit var tvStatusBadge: TextView
    private lateinit var tvWearHeadline: TextView
    private lateinit var tvHealthSub: TextView
    private lateinit var tvCapacityCompare: TextView
    private lateinit var tvTileLevel: TextView
    private lateinit var tvTileCurrent: TextView
    private lateinit var tvTileVoltage: TextView
    private lateinit var tvTileTemp: TextView
    private lateinit var tvSessionInfo: TextView
    private lateinit var btnToggleService: Button
    private lateinit var historyContainer: LinearLayout

    private val uiTicker = object : Runnable {
        override fun run() {
            refreshUi()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        setContentView(buildRootView())
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(uiTicker)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(uiTicker)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBox(fillHex: String, radiusDp: Int = 14, strokeHex: String? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) {
                setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun buildRootView(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }

        // Header
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "BatteryBox"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
        })
        titleCol.addView(TextView(this).apply {
            text = "Đo độ chai pin thực tế theo chu kỳ nạp"
            textSize = 12f
            setTextColor(Color.parseColor("#94A3B8"))
        })
        headerRow.addView(titleCol)

        tvStatusBadge = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        headerRow.addView(tvStatusBadge)
        root.addView(headerRow)

        // Card 1: Tổng quan sức khỏe / độ chai
        val healthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#132035", 16, "#1E3A5F")
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }

        healthCard.addView(TextView(this).apply {
            text = "ĐỘ CHAI PIN ƯỚC TÍNH"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
        })

        tvWearHeadline = TextView(this).apply {
            text = "Chưa có dữ liệu"
            textSize = 30f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, dp(4), 0, dp(2))
        }
        healthCard.addView(tvWearHeadline)

        tvHealthSub = TextView(this).apply {
            text = "Cắm sạc liên tục ≥ 20% để hệ thống tự tính chuẩn nhất."
            textSize = 13f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        healthCard.addView(tvHealthSub)

        tvCapacityCompare = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(8), 0, dp(10))
        }
        healthCard.addView(tvCapacityCompare)

        val btnEditDesign = makeButton("Chỉnh dung lượng thiết kế (mAh)", "#1E293B", "#38BDF8") {
            showEditDesignCapacityDialog()
        }
        healthCard.addView(btnEditDesign)
        root.addView(healthCard)

        // Grid 2x2 cảm biến trực tiếp
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val (tile1, tv1) = makeMetricTile("MỨC PIN")
        val (tile2, tv2) = makeMetricTile("DÒNG ĐIỆN")
        tvTileLevel = tv1
        tvTileCurrent = tv2
        row1.addView(tile1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row1.addView(tile2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        root.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val (tile3, tv3) = makeMetricTile("ĐIỆN ÁP")
        val (tile4, tv4) = makeMetricTile("NHIỆT ĐỘ")
        tvTileVoltage = tv3
        tvTileTemp = tv4
        row2.addView(tile3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row2.addView(tile4, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        root.addView(row2)

        // Card phiên sạc hiện tại + điều khiển service
        val sessionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#111C2E", 16, "#1E293B")
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        sessionCard.addView(TextView(this).apply {
            text = "PHIÊN SẠC ĐANG ĐO"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#10B981"))
        })

        tvSessionInfo = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, dp(6), 0, dp(12))
        }
        sessionCard.addView(tvSessionInfo)

        btnToggleService = makeButton("Bật theo dõi nền", "#10B981", "#06281E") {
            if (BatteryTrackerService.isRunning) {
                BatteryTrackerService.sendAction(this, BatteryTrackerService.ACTION_STOP)
            } else {
                BatteryTrackerService.start(this)
            }
            uiHandler.postDelayed({ refreshUi() }, 300L)
        }
        sessionCard.addView(btnToggleService)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val btnSaveNow = makeButton("Lưu phiên ngay", "#1E293B", "#F59E0B") {
            if (!BatteryTrackerService.isRunning) {
                Toast.makeText(this, "Hãy bật theo dõi nền trước", Toast.LENGTH_SHORT).show()
            } else {
                val sess = BatteryTrackerService.activeSession
                if (sess == null || sess.deltaPercent < 5) {
                    Toast.makeText(this, "Cần sạc tăng ít nhất 5% để lưu", Toast.LENGTH_SHORT).show()
                } else {
                    BatteryTrackerService.sendAction(this, BatteryTrackerService.ACTION_SAVE_SESSION)
                    Toast.makeText(this, "Đã lưu phiên đo vào lịch sử", Toast.LENGTH_SHORT).show()
                    uiHandler.postDelayed({ refreshUi() }, 300L)
                }
            }
        }

        val btnReset = makeButton("Đặt lại phiên", "#1E293B", "#CBD5E1") {
            if (BatteryTrackerService.isRunning) {
                BatteryTrackerService.sendAction(this, BatteryTrackerService.ACTION_RESET_SESSION)
                Toast.makeText(this, "Đã đặt lại mốc phiên sạc", Toast.LENGTH_SHORT).show()
            }
            uiHandler.postDelayed({ refreshUi() }, 300L)
        }

        actionRow.addView(btnSaveNow, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        actionRow.addView(btnReset, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        sessionCard.addView(actionRow)
        root.addView(sessionCard)

        // Lịch sử các phiên đo
        val histHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(18) }
        }

        histHeader.addView(TextView(this).apply {
            text = "LỊCH SỬ ĐO GẦN ĐÂY"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#94A3B8"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        val btnClear = TextView(this).apply {
            text = "Xóa lịch sử"
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                BatteryStore.clearHistory(this@MainActivity)
                refreshUi()
            }
        }
        histHeader.addView(btnClear)
        root.addView(histHeader)

        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        root.addView(historyContainer)

        scroll.addView(root)
        return scroll
    }

    private fun makeMetricTile(label: String): Pair<LinearLayout, TextView> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#111C2E", 14, "#1E293B")
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        box.addView(TextView(this).apply {
            text = label
            textSize = 10f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#64748B"))
        })
        val valueTv = TextView(this).apply {
            text = "--"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, dp(4), 0, 0)
        }
        box.addView(valueTv)
        return box to valueTv
    }

    private fun makeButton(title: String, bgHex: String, textHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            background = roundedBox(bgHex, 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onClick() }
        }
    }

    private fun showEditDesignCapacityDialog() {
        val current = BatteryStore.getDesignCapacityMah(this)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(current.toString())
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Dung lượng thiết kế (mAh)")
            .setMessage("Nhập dung lượng pin gốc theo thông số nhà sản xuất (ví dụ Nexus 7 2013 là 4325 mAh):")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                val v = input.text.toString().trim().toIntOrNull()
                if (v != null && v in 500..30_000) {
                    BatteryStore.setDesignCapacityMah(this, v)
                    refreshUi()
                } else {
                    Toast.makeText(this, "Giá trị không hợp lệ (500–30000 mAh)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun refreshUi() {
        val running = BatteryTrackerService.isRunning
        val snap = if (running) BatteryTrackerService.latestSnapshot else BatteryReader.readSnapshot(this)
        val designMah = BatteryStore.getDesignCapacityMah(this)
        val history = BatteryStore.loadHistory(this)
        val avgEstFull = BatteryStore.computeWeightedEstimatedFullMah(history)

        // Badge trạng thái service
        if (running) {
            tvStatusBadge.text = "● Đang đo nền"
            tvStatusBadge.setTextColor(Color.parseColor("#10B981"))
            tvStatusBadge.background = roundedBox("#064E3B", 20)
            btnToggleService.text = "Tắt theo dõi nền"
            btnToggleService.background = roundedBox("#7F1D1D", 10)
            btnToggleService.setTextColor(Color.parseColor("#FECACA"))
        } else {
            tvStatusBadge.text = "○ Chưa bật nền"
            tvStatusBadge.setTextColor(Color.parseColor("#94A3B8"))
            tvStatusBadge.background = roundedBox("#1E293B", 20)
            btnToggleService.text = "Bật theo dõi nền"
            btnToggleService.background = roundedBox("#10B981", 10)
            btnToggleService.setTextColor(Color.parseColor("#052E16"))
        }

        // Tổng quan độ chai
        if (avgEstFull != null) {
            val health = ((avgEstFull / designMah.toDouble()) * 100.0).coerceIn(5.0, 120.0)
            val wear = (100.0 - health).coerceIn(0.0, 95.0)
            tvWearHeadline.text = "Chai ~${"%.1f".format(wear)}%"
            tvWearHeadline.setTextColor(
                when {
                    wear < 15.0 -> Color.parseColor("#10B981")
                    wear < 28.0 -> Color.parseColor("#F59E0B")
                    else -> Color.parseColor("#F87171")
                }
            )
            tvHealthSub.text = "Sức khỏe pin ước tính: ${"%.1f".format(health)}% (dựa trên ${history.size} phiên đo)"
            tvCapacityCompare.text = "Dung lượng thực tế ước tính: ${"%.0f".format(avgEstFull)} mAh / $designMah mAh gốc"
        } else {
            val liveEst = BatteryTrackerService.activeSession?.estimatedFullMah()
            if (liveEst != null) {
                val health = ((liveEst / designMah.toDouble()) * 100.0).coerceIn(5.0, 120.0)
                val wear = (100.0 - health).coerceIn(0.0, 95.0)
                tvWearHeadline.text = "Tạm tính ~${"%.1f".format(wear)}%"
                tvWearHeadline.setTextColor(Color.parseColor("#38BDF8"))
                tvHealthSub.text = "Đang ước lượng từ phiên sạc hiện tại (Sức khỏe ~${"%.1f".format(health)}%)"
                tvCapacityCompare.text = "Ước tính tạm: ${"%.0f".format(liveEst)} mAh / $designMah mAh gốc"
            } else {
                tvWearHeadline.text = "Chưa có dữ liệu"
                tvWearHeadline.setTextColor(Color.parseColor("#F8FAFC"))
                tvHealthSub.text = "Bật theo dõi nền và cắm sạc tăng ≥ 20% để đo dung lượng nạp thực tế."
                tvCapacityCompare.text = "Dung lượng thiết kế đang đặt: $designMah mAh"
            }
        }

        // Grid cảm biến
        tvTileLevel.text = "${snap.level}% • ${snap.statusLabel()}\n${snap.pluggedLabel()}"
        val currentText = if (snap.currentMa == 0.0) {
            "Không báo dòng"
        } else {
            val sign = if (snap.isCharging) "+" else "-"
            "$sign${"%.0f".format(abs(snap.currentMa))} mA (${"%.1f".format(snap.powerWatts)} W)"
        }
        tvTileCurrent.text = currentText
        tvTileVoltage.text = "${"%.3f".format(snap.voltageV)} V\n(${snap.voltageMv} mV)"
        tvTileTemp.text = "${"%.1f".format(snap.tempC)} °C"
        tvTileTemp.setTextColor(
            when {
                snap.tempC >= 42f -> Color.parseColor("#F87171")
                snap.tempC >= 38f -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#F8FAFC")
            }
        )

        // Thông tin phiên sạc đang chạy
        val session = BatteryTrackerService.activeSession
        tvSessionInfo.text = if (session != null) {
            val (mah, method) = session.bestMeasuredMah()
            val est = session.estimatedFullMah()
            val estLine = if (est != null) {
                "Ước tính 100%: ${"%.0f".format(est)} mAh"
            } else {
                "Đang gom dữ liệu (cần tăng thêm ≥ 5%)"
            }
            val ccText = if (snap.chargeCounterMah > 0.0) {
                "ChargeCounter hiện tại: ${"%.0f".format(snap.chargeCounterMah)} mAh"
            } else {
                "Máy không trả ChargeCounter → dùng tích phân dòng"
            }
            "Mức pin: ${session.startLevel}% → ${session.endLevel}% (+${session.deltaPercent}%)\n" +
                "Đã nạp: ${"%.1f".format(mah)} mAh (nguồn: $method)\n" +
                "$estLine • Nhiệt đỉnh: ${"%.1f".format(session.maxTempC)}°C\n" +
                ccText
        } else {
            val ccHint = if (snap.chargeCounterMah > 0.0) {
                "Cảm biến ChargeCounter: ${"%.0f".format(snap.chargeCounterMah)} mAh (hỗ trợ tốt)"
            } else {
                "Cảm biến ChargeCounter: không có (sẽ tự đo bằng tích phân dòng)"
            }
            "Chưa có phiên sạc hoạt động.\nBật theo dõi nền rồi cắm sạc để tự động bắt đầu đo.\n$ccHint"
        }

        // Lịch sử đo
        historyContainer.removeAllViews()
        if (history.isEmpty()) {
            historyContainer.addView(TextView(this).apply {
                text = "Chưa có phiên đo nào được lưu."
                textSize = 13f
                setTextColor(Color.parseColor("#64748B"))
                setPadding(dp(4), dp(6), dp(4), dp(6))
            })
        } else {
            for (rec in history) {
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBox("#111C2E", 12, "#1E293B")
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                val tag = if (rec.reliable) "Tin cậy" else "Tham khảo"
                item.addView(TextView(this).apply {
                    text = "${dateFormat.format(Date(rec.timestampMs))}  •  ${rec.startLevel}% → ${rec.endLevel}%  •  [$tag]"
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(if (rec.reliable) Color.parseColor("#10B981") else Color.parseColor("#F59E0B"))
                })
                item.addView(TextView(this).apply {
                    text = "Nạp ${"%.0f".format(rec.measuredMah)} mAh → Ước tính ${"%.0f".format(rec.estimatedFullMah)} mAh " +
                        "(Sức khỏe ${"%.1f".format(rec.healthPercent)}% / Chai ${"%.1f".format(rec.wearPercent)}%)"
                    textSize = 13f
                    setTextColor(Color.parseColor("#E2E8F0"))
                    setPadding(0, dp(3), 0, 0)
                })
                item.addView(TextView(this).apply {
                    text = "Nguồn: ${rec.method} • Nhiệt đỉnh: ${"%.1f".format(rec.maxTempC)}°C • Gốc: ${rec.designMah} mAh"
                    textSize = 11f
                    setTextColor(Color.parseColor("#94A3B8"))
                    setPadding(0, dp(2), 0, 0)
                })
                historyContainer.addView(item)
            }
        }
    }
}
