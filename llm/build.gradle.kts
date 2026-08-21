// SPDX-License-Identifier: GPL-3.0-or-later

import com.android.build.api.dsl.LibraryExtension
import com.ichi2.anki.gradle.addAnkiBackendDependencies

plugins {
    id("ankidroid.android.library")
    alias(libs.plugins.kotlin.serialization)
}

configure<LibraryExtension> {
    // code should live inside com.ichi2.anki
    // namespace must be unique for resources generation.
    namespace = "com.ichi2.anki.llm"
    buildFeatures.buildConfig = false
}

dependencies {
    implementation(project(":anki-common"))
    implementation(project(":libanki"))
    implementation(project(":common"))

    // Only needed for test sources (e.g. anki.scheduler.CardAnswer.Rating in ReviewManagerTest) --
    // :llm's own main source talks to the collection through :libanki's types, not the backend directly.
    addAnkiBackendDependencies(project)

    implementation(libs.androidx.security.crypto)
    implementation(libs.commonmark)
    implementation(libs.jakewharton.timber)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.hamcrest)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit.vintage.engine)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.json)
    testImplementation(testFixtures(project(":libanki")))
    testImplementation(testFixtures(project(":anki-common")))
}
