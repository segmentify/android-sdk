#!/usr/bin/env bash
# Fails when the SDK's own code uses the not-null assertion (!!).
# A null there becomes a NullPointerException inside the host app; the code
# must handle the null instead (SFY-28805).
set -euo pipefail

sources="segmentifyandroidsdk/src/main"
found=$(grep -rn --include='*.kt' '!!' "$sources" || true)

if [ -n "$found" ]; then
  echo "Not-null assertions (!!) in $sources:"
  echo "$found"
  exit 1
fi
echo "No not-null assertions (!!) in $sources."
