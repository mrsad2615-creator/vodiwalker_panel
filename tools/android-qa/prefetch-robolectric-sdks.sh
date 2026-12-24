#!/usr/bin/env bash
# Warm and verify the exact Robolectric android-all-instrumented SDKs used by the
# test matrix before Robolectric's HttpURLConnection-based resolver starts tests.
# Mappings are from Robolectric 4.14.1 DefaultSdkProvider (preinstrumented i7).
set -euo pipefail

repo_root="${HOME}/.m2/repository/org/robolectric/android-all-instrumented"
base_url="https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented"
# API level -> Maven version in Robolectric 4.14.1 DefaultSdkProvider.
sdks=(
  "12-robolectric-7732740-i7"       # API 31
  "12.1-robolectric-8229987-i7"     # API 32
  "14-robolectric-10818077-i7"      # API 34
)

verify_artifact() {
  local file="$1" checksum="$1.sha512" expected
  [[ -s "$file" && -s "$checksum" ]] || return 1
  expected="$(tr -d '[:space:]' < "$checksum")"
  [[ "$expected" =~ ^[[:xdigit:]]{128}$ ]] || return 1
  printf '%s  %s\n' "$expected" "$file" | sha512sum --check --status
}

for version in "${sdks[@]}"; do
  directory="$repo_root/$version"
  mkdir -p "$directory"
  for extension in pom jar; do
    artifact="android-all-instrumented-$version.$extension"
    destination="$directory/$artifact"
    if verify_artifact "$destination"; then
      echo "Verified cached Robolectric SDK file: $artifact"
      continue
    fi

    rm -f "$destination" "$destination.sha512"
    for suffix in "$extension" "$extension.sha512"; do
      name="android-all-instrumented-$version.$suffix"
      temporary="$directory/.$name.download-$$"
      echo "Fetching Robolectric SDK file with bounded retries: $name"
      if [[ "$suffix" == "jar" ]]; then
        # SDK JARs are large; cap each attempt so an unreachable mirror cannot consume the job.
        curl --fail --silent --show-error --location \
          --connect-timeout 15 --max-time 90 --retry 1 --retry-all-errors --retry-delay 2 \
          "$base_url/$version/$name" --output "$temporary"
      else
        curl --fail --silent --show-error --location \
          --connect-timeout 10 --max-time 20 --retry 1 --retry-all-errors --retry-delay 2 \
          "$base_url/$version/$name" --output "$temporary"
      fi
      [[ -s "$temporary" ]] || { echo "Downloaded file is empty: $name" >&2; exit 1; }
      mv "$temporary" "$directory/$name"
    done
    verify_artifact "$destination" || {
      echo "SHA-512 verification failed for Robolectric SDK artifact: $destination" >&2
      exit 1
    }
  done
  echo "Robolectric API artifact verified: $version"
done
