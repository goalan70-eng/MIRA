buildscript {
    repositories { google() }
    dependencies { classpath("com.android.tools:r8:9.1.57") }
}
plugins {
    id("com.android.application") version "8.13.1" apply false
    kotlin("android") version "2.4.0" apply false
    kotlin("jvm") version "2.4.0" apply false
    kotlin("plugin.compose") version "2.4.0" apply false
    kotlin("kapt") version "2.4.0" apply false
    id("com.google.gms.google-services") version "4.4.4" apply false
}
