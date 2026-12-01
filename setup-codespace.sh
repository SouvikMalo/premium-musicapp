#!/usr/bin/env bash
set -e

# ---------- Java (needed by Gradle + Android) ----------
if ! command -v java > /dev/null 2>&1; then
  echo ">> Java not found, installing JDK 17..."
  sudo apt-get update -y
  sudo apt-get install -y openjdk-17-jdk
fi

# ---------- Android SDK ----------
export ANDROID_HOME="$HOME/android-sdk"
mkdir -p "$ANDROID_HOME/cmdline-tools"

if [ ! -d "$ANDROID_HOME/cmdline-tools/latest" ]; then
  echo ">> Downloading Android command-line tools..."
  cd /tmp
  curl -sSLo cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q -o cmdtools.zip
  mv cmdline-tools "$ANDROID_HOME/cmdline-tools/latest"
  cd - > /dev/null
fi

SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"

echo ">> Accepting licenses and installing SDK packages..."
yes | "$SDKMANAGER" --licenses > /dev/null || true
"$SDKMANAGER" "platform-tools" "platforms;android-34" "build-tools;34.0.0"

echo "sdk.dir=$ANDROID_HOME" > local.properties

# ---------- Gradle wrapper (no SDKMAN needed) ----------
if [ ! -f gradlew ]; then
  echo ">> Downloading Gradle 8.9 to generate the wrapper..."
  GRADLE_DIR="$HOME/gradle-dist"
  mkdir -p "$GRADLE_DIR"
  if [ ! -d "$GRADLE_DIR/gradle-8.9" ]; then
    curl -sSLo /tmp/gradle.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
    unzip -q -o /tmp/gradle.zip -d "$GRADLE_DIR"
  fi
  "$GRADLE_DIR/gradle-8.9/bin/gradle" wrapper --gradle-version 8.9
fi

chmod +x gradlew
echo ">> Done. Now run: ./gradlew assembleDebug"
