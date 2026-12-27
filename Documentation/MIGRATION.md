# Start with the known working Ride-it baseline on Windows

## 1. Extract the starter
Extract once into `D:\new project` so the new root is:

    D:\new project\Ride-it

Do not extract it over your existing project. Leave the previous project
and patch zips outside the new root. Starter contains the latest verified
OLED firmware, documentation, scripts, and tests. The Android folder contains
a README only until the working project is imported.

## 2. Copy your full working Android Studio project

Original project root (last path used in our patch commands):

    D:\new project\NewBikeDashboard\NewBikeDashboard_V3_0_1\NewBikeDashboard_V3_0_1\Android\BikeDashboard

Destination:

    D:\new project\Ride-it\Android\BikeDashboard

Close Android Studio and run PowerShell:

    Set-Location "D:\new project\Ride-it"
    powershell -ExecutionPolicy Bypass -File ".\Scripts\Import-Android.ps1" -SourceAndroid "D:\new project\NewBikeDashboard\NewBikeDashboard_V3_0_1\NewBikeDashboard_V3_0_1\Android\BikeDashboard"

Adjust the source path if you moved it after the previous patch. This checks
the Gradle project structure and the `V31_RIDE_BOOT` marker, copies into a
temporary new folder, verifies, and places the new copy in Android/BikeDashboard.
It does not delete or modify the old source. If a destination exists, it stops.
If the marker is absent, locate the locally tested Android project before
proceeding. Never use a V3.0.1 ZIP or a changed-files-only Android folder as the
full project.

### Manual alternative
Copy the entire original Android/BikeDashboard folder to Ride-it/Android.
Do NOT copy it one level deeper (BikeDashboard/BikeDashboard).

Keep app/ (including the entire src tree and any libs), gradle/ (including the
wrapper JAR), gradlew, gradlew.bat, settings.gradle, build.gradle,
gradle.properties, proguard rules and any required local build config or
dependency files. Do not copy build/, .gradle/, .idea/, .bikepatch-backups/,
APKs, patch ZIPs, caches, local history or private credentials. Android Studio
can recreate its machine-specific metadata. Keep legitimate .jar, .aar, .so
or other dependency/asset files if the project actually uses them.

The script retains local.properties locally if present so you can keep using
the existing local Android SDK path. It is ignored by Git. Some private
configuration files are excluded; restore them locally if a build requires them,
but never stage or publish secrets. Review any credential-like fields in
gradle.properties and other retained source/config files.

## 3. Check the structure and build

    powershell -ExecutionPolicy Bypass -File ".\Scripts\Check-Repository.ps1"

Open **D:\new project\Ride-it\Android\BikeDashboard** as the Android Studio
project. Select the existing legacyArmonlyDebug variant. Or build in PowerShell:

    Set-Location "D:\new project\Ride-it\Android\BikeDashboard"
    .\gradlew.bat :app:assembleLegacyArmonlyDebug

Use your existing JDK/Android SDK setup (JAVA_HOME where necessary).
Do not force a clean rebuild or download extra SDKs if the existing setup works.
Expected APK folder: app\build\outputs\apk\...
If the new location gives a build error, send the first error; keep the old
working source intact. Rebuild may fetch dependencies already needed by the
original project. OsmAnd dependencies currently use upstream snapshot versions;
an identical source tree does not guarantee reproducible binaries if those
external snapshots change.

The OLED firmware is already included exactly as in the RideFix patch.
It is at:

    Firmware\OLED\BikeDashboard_V3_1_RideFix\BikeDashboard_V3_1_RideFix.ino

Do not upload again merely for organizing folders. Open the sketch only for
future editing or rebuilding. No new phone install or flash is needed solely
because the folder location changed. The Android package ID, app label and
runtime behavior are intentionally unchanged in this migration.

## 4. First Git commit (after verifying the new local project)

Return to the repository root, never to the inner Android project:

    Set-Location "D:\new project\Ride-it"
    git init -b main
    git status --short
    git remote -v

The root .gitignore excludes common generated files/private configs. Check
all prospective tracked files, including Gradle config and dependencies.
Run Check-Repository.ps1 to identify large files; source dependencies larger
than GitHub's upload limit need an appropriate dependency distribution strategy,
not deletion from a working local project.

After reviewing and excluding secrets, unauthorized files and large binaries:

    git add .
    git status
    git diff --cached --stat

Review staged contents and do not commit until satisfied.

    git commit -m "Import stable Ride-it V3.1 baseline"
    git remote add origin https://github.com/herryambaliya/Ride-it.git
    git push -u origin main
    git tag -a v3.1-ridefix -m "Live-tested navigation baseline"
    git push origin v3.1-ridefix

This assumes your remote is empty and no origin is set. If the remote already
has a README/commit or origin exists, stop, inspect `git remote -v` and
`git ls-remote origin` and reconcile histories intentionally. Do not force push.
If git init -b is unavailable, use git init then git branch -M main after commit.
Sign in through the Git credential manager if prompted; do not share credentials.

Keep the repo private until the OsmAnd and other license review is completed.

## 5. Future development
For fixes:

    git switch main
    git pull --ff-only
    git switch -c feature/navigation-reliability

Later use feature/mappls and feature/tft-display. Test before merging to main.
No further separate ZIP backup trees need to live inside Ride-it. Keep old
copies outside the repo until migration, build and Git verification are complete.
