#!/usr/bin/env bash
# Toolchain environment for this project (local JDK + Android SDK, no root needed)
export JAVA_HOME="$HOME/toolchains/jdk17"
export ANDROID_HOME="$HOME/toolchains/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE="$HOME/toolchains/gradle-8.9/bin/gradle"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
