# Android

Import your **complete current working** Android Studio project into:

    Android/BikeDashboard/

It must directly contain app/, gradle/, gradlew, gradlew.bat, settings.gradle,
build.gradle and gradle.properties (or the equivalent Kotlin DSL build files).
The included migration script checks the actual known RideFix app marker and
copies the project, excluding generated output and private keys.

Do not copy only Kotlin files or replace the local project with an old ZIP.
Retain assets, resources, manifests, Gradle wrapper JAR, required libraries,
dependency definitions, flavors and package ID. The source-level app name is
unchanged; Ride-it is the repository/project name for now.
