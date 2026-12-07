package com.kakeatelier.bridges.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kakeatelier.bridges.R
import com.kakeatelier.bridges.data.ProgressRepository
import com.kakeatelier.bridges.databinding.ItemArchiveDayBinding
import com.kakeatelier.bridges.databinding.SheetDailyArchiveBinding
import com.kakeatelier.bridges.engine.DailySeed
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Clean monthly calendar sheet displaying completed daily charts via DailySeed.
 * Players can launch or revisit any daily date up to today.
 */
object DailyArchiveSheet {

    private data class CalendarCell(
        val dayOfMonth: Int?,
        val dateKey: String?,
        val isToday: Boolean,
        val isFuture: Boolean,
        val isCompleted: Boolean
    )

    fun show(
        context: Context,
        palette: ThemePalette,
        progressRepo: ProgressRepository,
        onDateSelected: (String) -> Unit
    ): BottomSheetDialog {
        val dialog = BottomSheetDialog(context, R.style.ThemeOverlay_KakeBridges_BottomSheetDialog)
        val binding = SheetDailyArchiveBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        val density = context.resources.displayMetrics.density
        val todayKey = DailySeed.todayDateKey()
        val completedDates = progressRepo.getCompletedDailyDates()

        val todayCal = Calendar.getInstance()
        val currentYear = todayCal.get(Calendar.YEAR)
        val currentMonth = todayCal.get(Calendar.MONTH) + 1 // 1..12

        var shownYear = currentYear
        var shownMonth = currentMonth

        // Theme surfaces & controls
        binding.archiveSheetRoot.setBackgroundColor(palette.surfaceTile)
        binding.archiveHandle.background = GradientDrawable().apply {
            setColor(palette.gridLine)
            cornerRadius = 2f * density
        }
        binding.tvArchiveTitle.setTextColor(palette.numeral)
        binding.tvArchiveSubtitle.setTextColor(palette.mutedText)
        binding.tvMonthLabel.setTextColor(palette.numeral)
        binding.btnArchiveClose.setColorFilter(palette.numeral)
        binding.btnPrevMonth.setColorFilter(palette.numeral)
        binding.btnNextMonth.setColorFilter(palette.numeral)
        binding.tvLegendDone.setTextColor(palette.mutedText)
        binding.tvLegendToday.setTextColor(palette.mutedText)

        binding.legendDoneDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(palette.satisfiedRim)
        }
        binding.legendTodayRing.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(android.graphics.Color.TRANSPARENT)
            setStroke((1.8f * density).toInt().coerceAtLeast(2), palette.brassPin)
        }

        // Populate localized weekday headers respecting user's locale firstDayOfWeek
        val firstDayOfWeek = Calendar.getInstance().firstDayOfWeek
        val shortWeekdays = DateFormatSymbols.getInstance(Locale.getDefault()).shortWeekdays
        binding.weekdayHeaderRow.removeAllViews()
        for (i in 0 until 7) {
            val dayConst = ((firstDayOfWeek - 1 + i) % 7) + 1
            val rawName = shortWeekdays.getOrNull(dayConst).orEmpty()
            val label = if (rawName.length > 2) rawName.substring(0, 2) else rawName
            val tv = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                gravity = Gravity.CENTER
                text = label
                textSize = 12f
                setTextColor(palette.mutedText)
            }
            binding.weekdayHeaderRow.addView(tv)
        }

        val adapter = DayAdapter(palette) { dateKey ->
            dialog.dismiss()
            onDateSelected(dateKey)
        }
        binding.rvArchiveCalendar.layoutManager = GridLayoutManager(context, 7)
        binding.rvArchiveCalendar.adapter = adapter

        fun renderMonth() {
            val displayCal = Calendar.getInstance().apply {
                set(Calendar.YEAR, shownYear)
                set(Calendar.MONTH, shownMonth - 1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val monthFmt = SimpleDateFormat("LLLL yyyy", Locale.getDefault())
            binding.tvMonthLabel.text = monthFmt.format(displayCal.time)

            val atLatestMonth = (shownYear > currentYear) ||
                (shownYear == currentYear && shownMonth >= currentMonth)
            binding.btnNextMonth.isEnabled = !atLatestMonth
            binding.btnNextMonth.alpha = if (atLatestMonth) 0.28f else 1f

            val atEarliestMonth = (shownYear <= MIN_ARCHIVE_YEAR && shownMonth <= 1)
            binding.btnPrevMonth.isEnabled = !atEarliestMonth
            binding.btnPrevMonth.alpha = if (atEarliestMonth) 0.28f else 1f

            val firstDow = displayCal.get(Calendar.DAY_OF_WEEK)
            val leadingBlanks = (firstDow - firstDayOfWeek + 7) % 7
            val daysInMonth = DailySeed.daysInMonth(shownYear, shownMonth)

            val cells = ArrayList<CalendarCell>(leadingBlanks + daysInMonth)
            repeat(leadingBlanks) {
                cells.add(CalendarCell(null, null, isToday = false, isFuture = false, isCompleted = false))
            }
            for (day in 1..daysInMonth) {
                val key = DailySeed.dateKey(shownYear, shownMonth, day)
                cells.add(
                    CalendarCell(
                        dayOfMonth = day,
                        dateKey = key,
                        isToday = key == todayKey,
                        isFuture = key > todayKey,
                        isCompleted = key in completedDates
                    )
                )
            }
            adapter.submit(cells)
        }

        binding.btnPrevMonth.setOnClickListener {
            if (shownMonth == 1) {
                shownYear -= 1
                shownMonth = 12
            } else {
                shownMonth -= 1
            }
            renderMonth()
        }

        binding.btnNextMonth.setOnClickListener {
            if (shownMonth == 12) {
                shownYear += 1
                shownMonth = 1
            } else {
                shownMonth += 1
            }
            renderMonth()
        }

        binding.btnArchiveClose.setOnClickListener { dialog.dismiss() }

        renderMonth()
        dialog.show()
        return dialog
    }

    private class DayAdapter(
        private val palette: ThemePalette,
        private val onPickDate: (String) -> Unit
    ) : RecyclerView.Adapter<DayAdapter.DayViewHolder>() {

        private var items: List<CalendarCell> = emptyList()

        fun submit(newItems: List<CalendarCell>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DayViewHolder {
            val binding = ItemArchiveDayBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return DayViewHolder(binding)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
            holder.bind(items[position], palette, onPickDate)
        }

        class DayViewHolder(private val binding: ItemArchiveDayBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(cell: CalendarCell, palette: ThemePalette, onPickDate: (String) -> Unit) {
                val ctx = binding.root.context
                val density = ctx.resources.displayMetrics.density

                if (cell.dayOfMonth == null || cell.dateKey == null) {
                    binding.tvDayNumber.text = ""
                    binding.dayBgCircle.background = null
                    binding.dayStampDot.visibility = View.GONE
                    binding.dayCellRoot.isClickable = false
                    binding.dayCellRoot.isFocusable = false
                    binding.dayCellRoot.setOnClickListener(null)
                    binding.dayCellRoot.contentDescription = null
                    return
                }

                binding.tvDayNumber.text = String.format(Locale.getDefault(), "%d", cell.dayOfMonth)

                val statusText = when {
                    cell.isCompleted -> ctx.getString(R.string.kake_archive_status_done)
                    cell.isFuture -> ctx.getString(R.string.kake_archive_status_locked)
                    else -> ctx.getString(R.string.kake_archive_status_open)
                }
                binding.dayCellRoot.contentDescription = ctx.getString(
                    R.string.kake_archive_day_cd,
                    cell.dateKey,
                    statusText
                )

                val circle = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    when {
                        cell.isCompleted -> {
                            setColor(palette.satisfiedFill)
                            setStroke(
                                (1.5f * density).toInt().coerceAtLeast(1),
                                if (cell.isToday) palette.brassPin else palette.satisfiedRim
                            )
                        }
                        cell.isToday -> {
                            setColor(android.graphics.Color.TRANSPARENT)
                            setStroke((2f * density).toInt().coerceAtLeast(2), palette.brassPin)
                        }
                        else -> {
                            setColor(android.graphics.Color.TRANSPARENT)
                        }
                    }
                }
                binding.dayBgCircle.background = circle

                binding.tvDayNumber.setTextColor(
                    when {
                        cell.isFuture -> ThemePalette.withAlpha(palette.mutedText, 90)
                        cell.isCompleted -> palette.satisfiedRim
                        cell.isToday -> palette.numeral
                        else -> palette.numeral
                    }
                )

                if (cell.isCompleted) {
                    binding.dayStampDot.visibility = View.VISIBLE
                    binding.dayStampDot.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(palette.stampVermilion)
                    }
                } else {
                    binding.dayStampDot.visibility = View.GONE
                }

                if (cell.isFuture) {
                    binding.dayCellRoot.isClickable = false
                    binding.dayCellRoot.isFocusable = false
                    binding.dayCellRoot.setOnClickListener(null)
                } else {
                    binding.dayCellRoot.isClickable = true
                    binding.dayCellRoot.isFocusable = true
                    binding.dayCellRoot.setOnClickListener { onPickDate(cell.dateKey) }
                }
            }
        }
    }

    private const val MIN_ARCHIVE_YEAR = 2024
}
