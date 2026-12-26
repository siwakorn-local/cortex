#!/bin/bash
# Cortex basic command-line tools installer.
# Runs once on first launch (with Skip / Retry in the app) and again when chosen in Settings.
# Exit codes: 0 installed/already installed, 69 no network, 75 package manager busy, 1 other failure.

set -u
export DEBIAN_FRONTEND=noninteractive
export DEBCONF_NONINTERACTIVE_SEEN=true

PACKAGES=(curl ca-certificates git nano unzip zip file python3 openssh-client tmux fzf chafa)

emit() {
    printf 'CORTEX_TOOLS_STATUS:%s\n' "$*"
}

fail_with() {
    code="$1"
    message="$2"
    printf 'CORTEX_TOOLS_ERROR:%s\n' "$message"
    exit "$code"
}

classify_failure() {
    local out="$1"
    CLASSIFIED=1
    case "$out" in
        *"Could not get lock"*|*"Unable to acquire the dpkg frontend lock"*|*"Unable to lock"*|*"is another process using it"*|*"Waiting for cache lock"*|*"another process"*)
            CLASSIFIED=75
            return
            ;;
    esac
    case "$out" in
        *"Temporary failure resolving"*|*"Could not resolve"*|*"Failed to fetch"*|*"Unable to fetch some archives"*|*"Network is unreachable"*|*"Connection timed out"*|*"Could not connect"*|*"No route to host"*|*"Temporary failure in name resolution"*)
            CLASSIFIED=69
            return
            ;;
    esac
}

emit "Preparing to install basic tools..."
missing=()
for pkg in "${PACKAGES[@]}"; do
    if ! dpkg-query -W -f='${Status}\n' "$pkg" 2>/dev/null | grep -q '^install ok installed$'; then
        missing+=("$pkg")
    fi
done

if [ "${#missing[@]}" -eq 0 ]; then
    emit "All basic tools are already installed."
    exit 0
fi

emit "Checking network connection..."
if command -v getent >/dev/null 2>&1; then
    check_host() {
        if command -v timeout >/dev/null 2>&1; then
            timeout 8 getent hosts "$1" >/dev/null 2>&1
        else
            getent hosts "$1" >/dev/null 2>&1
        fi
    }
    if ! check_host archive.ubuntu.com && ! check_host ports.ubuntu.com; then
        emit "No network connection."
        fail_with 69 "No network connection"
    fi
fi

APT_OPTS=(
    -o "DPkg::Lock::Timeout=20"
    -o "Acquire::Retries=1"
    -o "Acquire::http::Timeout=15"
    -o "Acquire::https::Timeout=15"
)

emit "Updating package lists..."
out=$(/usr/bin/apt-get "${APT_OPTS[@]}" update 2>&1)
code=$?
if [ "$code" -ne 0 ]; then
    printf '%s\n' "$out"
    classify_failure "$out"
    if [ "$CLASSIFIED" = "75" ]; then
        emit "The package manager is busy."
        fail_with 75 "The package manager is busy"
    elif [ "$CLASSIFIED" = "69" ]; then
        emit "No network connection."
        fail_with 69 "No network connection"
    else
        emit "Could not update package lists."
        fail_with 1 "Could not update package lists"
    fi
fi

emit "Installing: ${missing[*]}"
out=$(/usr/bin/apt-get "${APT_OPTS[@]}" install -y --no-install-recommends "${missing[@]}" 2>&1)
code=$?
if [ "$code" -ne 0 ]; then
    printf '%s\n' "$out"
    classify_failure "$out"
    if [ "$CLASSIFIED" = "75" ]; then
        emit "The package manager is busy."
        fail_with 75 "The package manager is busy"
    elif [ "$CLASSIFIED" = "69" ]; then
        emit "No network connection."
        fail_with 69 "No network connection"
    else
        emit "Some basic tools could not be installed."
        fail_with 1 "Installation failed"
    fi
fi

# Verify every requested package ended up installed (helps detect a mirror problem).
still_missing=()
for pkg in "${PACKAGES[@]}"; do
    if ! dpkg-query -W -f='${Status}\n' "$pkg" 2>/dev/null | grep -q '^install ok installed$'; then
        still_missing+=("$pkg")
    fi
done
if [ "${#still_missing[@]}" -ne 0 ]; then
    emit "Could not install: ${still_missing[*]}"
    fail_with 1 "Some basic tools are missing"
fi

emit "Basic tools installed."
exit 0
