#!/usr/bin/env bash
mkdir -p report-emulator
gradle connectedDebugAndroidTest --stacktrace > report-emulator/test.log 2>&1
status=$?
adb logcat -d -s NoorE2E AndroidRuntime TestRunner > report-emulator/logcat.txt
adb pull /sdcard/Pictures/NoorTests report-emulator/screens || true
exit $status
