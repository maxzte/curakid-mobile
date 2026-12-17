package com.misterio.curakid.feature.development

import androidx.annotation.StringRes

enum class GrowthChartType(@param:StringRes val labelRes: Int) {
    WeightForAge(R.string.chart_type_weight),
    HeightForAge(R.string.chart_type_height),
    WeightForHeight(R.string.chart_type_wfh),
    BMI(R.string.chart_type_bmi),
    HeadCircumference(R.string.chart_type_head)
}
