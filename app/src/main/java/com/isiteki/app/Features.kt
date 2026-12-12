package com.isiteki.app

import com.isiteki.app.feature.character.CharacterFeature
import com.isiteki.app.feature.focus.FocusFeature
import com.isiteki.app.feature.milestone.MilestoneFeature
import com.isiteki.app.feature.month.MonthFeature
import com.isiteki.app.feature.onboarding.OnboardingFeature
import com.isiteki.app.feature.plan.PlanFeature
import com.isiteki.app.feature.prepare.PrepareFeature
import com.isiteki.app.feature.review.ReviewFeature
import com.isiteki.app.feature.settings.SettingsFeature
import com.isiteki.app.feature.tasks.TasksFeature
import com.isiteki.app.feature.today.TodayFeature
import com.isiteki.app.navigation.Feature

/** REGISTRO de features activas. El orden de la lista es el orden de las pestañas. */
val Features: List<Feature> = listOf(
    OnboardingFeature,
    TodayFeature,
    TasksFeature,
    ReviewFeature,
    PlanFeature,
    FocusFeature,
    MonthFeature,
    PrepareFeature,
    CharacterFeature,
    SettingsFeature,
    MilestoneFeature,
)
