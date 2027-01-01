#!/usr/bin/env bash
# Signs the build for testers and puts it where their phones look for it: the GitHub release "android-test".
#   KEEPSKY_TEST_KEY=... GH_TOKEN=... tools/publish_friends.sh app-friends-unsigned.apk
# The file that says there is something new goes up last, when what it speaks of is already there.
set -euo pipefail
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
here="$(cd "$(dirname "$0")" && pwd)"
repo="${GITHUB_REPOSITORY:-mahak867/Keepsky}"
tag=android-test
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

python3 "$here/friends_key.py" "$work/key.p12" "$work/lock"
"$tools/apksigner" sign --ks "$work/key.p12" --ks-type PKCS12 --ks-pass "file:$work/lock" --out "$work/signed.apk" "$1"
rm -f "$work/key.p12" "$work/lock"
"$tools/apksigner" verify "$work/signed.apk"
certificate() { "$tools/apksigner" verify --print-certs "$1" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1; }
badging="$("$tools/aapt2" dump badging "$work/signed.apk" | head -1)"
code="$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$badging")"
name="$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<<"$badging")"
[ -n "$code" ] && [ -n "$name" ]

if gh release view "$tag" -R "$repo" >/dev/null 2>&1; then
  # What is out there now has to be older and signed with the same key, or nobody's phone could take this one.
  if gh release download "$tag" -R "$repo" -p keepsky.apk -O "$work/last.apk" 2>/dev/null; then
    if [ "$(certificate "$work/last.apk")" != "$(certificate "$work/signed.apk")" ]; then
      echo "::error::KEEPSKY_TEST_KEY isn't the one the last test build was signed with. Put the old one back."; exit 1
    fi
    last="$("$tools/aapt2" dump badging "$work/last.apk" | head -1 | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p")"
    if [ "$code" -le "$last" ]; then echo "Version $last is out already; $code isn't newer."; exit 0; fi
  fi
else
  gh release create "$tag" -R "$repo" --prerelease --latest=false --target "${GITHUB_SHA:-main}" --title "Keepsky for Android, test version" --notes-file "$here/friends-page.md"
fi
cp "$work/signed.apk" "$work/keepsky-$code.apk"
cp "$work/signed.apk" "$work/keepsky.apk"
python3 - "$work" "$code" "$name" <<'P'
import hashlib, json, pathlib, sys
folder, code, name = pathlib.Path(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
apk = folder / f"keepsky-{code}.apk"
raw = apk.read_bytes()
(folder / "update.json").write_text(json.dumps({"versionCode": code, "versionName": name, "apk": apk.name, "size": len(raw), "sha256": hashlib.sha256(raw).hexdigest()}))
P
gh release upload "$tag" -R "$repo" "$work/keepsky-$code.apk" --clobber
gh release upload "$tag" -R "$repo" "$work/keepsky.apk" --clobber
gh release upload "$tag" -R "$repo" "$work/update.json" --clobber
gh release edit "$tag" -R "$repo" --notes-file "$here/friends-page.md" >/dev/null
# The newest three stay, for a phone that is in the middle of fetching one.
gh release view "$tag" -R "$repo" --json assets --jq '.assets[].name' | grep -E '^keepsky-[0-9]+\.apk$' | sort -V | head -n -3 | while read -r old; do gh release delete-asset "$tag" "$old" -R "$repo" --yes; done
echo "Version $name is out."
