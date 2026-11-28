#!/usr/bin/env bash
# The published POM declares no dependencies: each app brings its own OkHttp,
# 3.x or 4.x. The SDK is compiled against OkHttp 4, so its bytecode must only
# use members OkHttp 3 also has (SFY-28793). Fails on the 4.x-only members
# that Kotlin call syntax reaches for:
#   - okhttp3.*$Companion   (toMediaType(), toRequestBody(), ...)
#   - HttpLoggingInterceptor.level(Level), the setter of `level = ...`
set -euo pipefail

classes_dir="${1:?usage: check_okhttp3_compat.sh <compiled classes dir>}"
found=$(find "$classes_dir" -name '*.class' -print0 \
  | xargs -0 javap -c -p 2>/dev/null \
  | grep -E 'okhttp3/[A-Za-z0-9_/$]*\$Companion|okhttp3/logging/HttpLoggingInterceptor\.level:\(' || true)

if [ -n "$found" ]; then
  echo "The SDK uses OkHttp members that OkHttp 3 does not have:"
  echo "$found"
  exit 1
fi
echo "The SDK only uses OkHttp members that OkHttp 3 also has."
