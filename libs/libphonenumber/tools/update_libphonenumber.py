#!/usr/bin/env python3
# Copyright (C) 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import argparse
import os
import re
import subprocess
import sys

# Global path constants
EXTERNAL_DIR_REL = "external/libphonenumber"
TELEPHONY_LIB_DIR_REL = "packages/modules/Telephony/libs/libphonenumber"
TRACKING_FILE_NAME = "last_synced_commit.txt"
TARGET_JAR_NAME = "libphonenumber-platform-nogeocoder.jar"
BUILT_JAR_REL = "out/soong/.intermediates/external/libphonenumber/libphonenumber-platform-nogeocoder/android_common/withres/libphonenumber-platform-nogeocoder.jar"

def get_workspace_root():
    # Find workspace root by looking for build/envsetup.sh
    current_dir = os.path.abspath(os.getcwd())
    while current_dir != os.path.dirname(current_dir):
        if os.path.exists(os.path.join(current_dir, "build/envsetup.sh")):
            return current_dir
        current_dir = os.path.dirname(current_dir)
    return None

def run_command(cmd, cwd=None, shell=False):
    print(f"Running: {cmd if isinstance(cmd, str) else ' '.join(cmd)}")
    kwargs = {
        "cwd": cwd,
        "shell": shell,
        "stdout": subprocess.PIPE,
        "stderr": subprocess.STDOUT,
        "text": True
    }
    if shell:
        kwargs["executable"] = "/bin/bash"
    result = subprocess.run(cmd, **kwargs)
    if result.returncode != 0:
        print(f"Error executing command. Exit code: {result.returncode}", file=sys.stderr)
        print(f"Output:\n{result.stdout}", file=sys.stderr)
        raise subprocess.CalledProcessError(result.returncode, cmd, result.stdout, "")
    return result.stdout.strip()

def check_paths_exist(paths):
    for path, description in paths.items():
        if not os.path.exists(path):
            print(f"Error: {description} not found at {path}", file=sys.stderr)
            sys.exit(1)

def get_latest_commit_info(external_dir):
    latest_commit = run_command(["git", "-C", external_dir, "rev-parse", "HEAD"])
    latest_commit_subject = run_command(["git", "-C", external_dir, "log", "-1", "--format=%s"])
    return latest_commit, latest_commit_subject

def get_last_synced_commit(tracking_file):
    if os.path.exists(tracking_file):
        with open(tracking_file, "r") as f:
            return f.read().strip()
    return ""

def build_libphonenumber(workspace_root, target):
    print("Building libphonenumber-platform-nogeocoder...")
    build_cmd = f"source build/envsetup.sh && lunch {target} && m libphonenumber-platform-nogeocoder"
    run_command(build_cmd, cwd=workspace_root, shell=True)

def copy_jar_file(src, dest):
    if not os.path.exists(src):
        print(f"Error: Built jar not found at {src}", file=sys.stderr)
        sys.exit(1)
    print(f"Copying {src} to {dest}...")
    subprocess.run(["cp", src, dest], check=True)

def update_tracking_file(tracking_file, commit_hash):
    print(f"Updating last_synced_commit.txt with {commit_hash}...")
    with open(tracking_file, "w") as f:
        f.write(commit_hash + "\n")

def run_telephony_tests(workspace_root, target):
    print("=" * 60)
    print("IMPORTANT: Running tests requires a connected device or emulator.")
    print("Ensure you have a device connected (adb devices).")
    print("=" * 60)
    print("Running TelephonyModuleTests...")
    test_cmd = f"source build/envsetup.sh && lunch {target} && atest TelephonyModuleTests"
    try:
        run_command(test_cmd, cwd=workspace_root, shell=True)
    except subprocess.CalledProcessError:
        print("Tests failed! Please inspect test errors.", file=sys.stderr)

def create_git_commit(workspace_root, telephony_repo_dir, latest_commit, latest_commit_subject):
    # Check if dirty (optional, but good for debugging)
    run_command(["git", "-C", telephony_repo_dir, "status", "--porcelain"])

    # Add files
    run_command(["git", "-C", telephony_repo_dir, "add", "libs/libphonenumber/libphonenumber-platform-nogeocoder.jar", "libs/libphonenumber/last_synced_commit.txt"])

    # Commit
    commit_msg = (
        f"Update libphonenumber.jar to external/libphonenumber commit {latest_commit[:8]}\n\n"
        f"Updates the precompiled telephony libphonenumber jar to sync with the latest external/libphonenumber.\n"
        f"Synced commit: {latest_commit}\n"
        f"Latest external/libphonenumber commit message: {latest_commit_subject}\n\n"
        f"Test: atest TelephonyModuleTests\n"
    )

    # Write temporary file for commit message
    commit_msg_file = os.path.join(telephony_repo_dir, "temp_commit_msg.txt")
    with open(commit_msg_file, "w") as f:
        f.write(commit_msg)

    # Check if there are actual changes staged to commit
    # git diff --cached --quiet returns 0 if no changes, 1 if changes exist
    has_changes = False
    try:
        subprocess.run(["git", "-C", telephony_repo_dir, "diff", "--cached", "--quiet"], check=True)
    except subprocess.CalledProcessError:
        has_changes = True

    if has_changes:
        run_command(["git", "-C", telephony_repo_dir, "commit", "-F", "temp_commit_msg.txt"])
        print("\nCL created successfully! Review changes with:")
        print(f"  git -C {telephony_repo_dir} log -1 -p")
        print("Uploading CL...")
        try:
            output = run_command(["repo", "upload", telephony_repo_dir, "-c", "-y", "--no-verify"])
            print("\nCL uploaded successfully!")
            print(output)

            match = re.search(r'(https://[^ ]+-review.[^ ]+.com/(?:c/[^ ]+/\+/)?(\d+))', output)
            if match:
                cl_url = match.group(1)
                cl_number = match.group(2)
                print(f"\nCL Link: {cl_url}")
            else:
                print("\nCould not parse CL link from repo upload output.")
        except subprocess.CalledProcessError:
            print(f"\nFailed to upload CL automatically.", file=sys.stderr)
            print("If you see 'Author identity unknown', please configure your git user.name and user.email.", file=sys.stderr)
            print(f"You can try manually with: repo upload {telephony_repo_dir} --no-verify", file=sys.stderr)
    else:
        print("\nNo changes to commit. The branch is already up-to-date with this libphonenumber version.")

    os.remove(commit_msg_file)

def main():
    parser = argparse.ArgumentParser(description="Automate libphonenumber jar updates in telephonycore.")
    parser.add_argument("--target", required=True, help="Lunch target to build with (e.g. <device_name>-trunk_staging-eng)")
    parser.add_argument("--force", action="store_true", help="Force build and update even if no new commits in external/libphonenumber")
    parser.add_argument("--run-tests", action="store_true", help="Run TelephonyModuleTests after build")
    parser.add_argument("--workspace", help="Path to the Android workspace root")
    args = parser.parse_args()

    workspace_root = args.workspace or get_workspace_root()
    if not workspace_root:
        print("Error: Could not find Android workspace root (build/envsetup.sh not found in parent directories). Use --workspace to specify.", file=sys.stderr)
        sys.exit(1)

    print(f"Workspace root: {workspace_root}")

    external_dir = os.path.join(workspace_root, EXTERNAL_DIR_REL)
    telephony_lib_dir = os.path.join(workspace_root, TELEPHONY_LIB_DIR_REL)
    tracking_file = os.path.join(telephony_lib_dir, TRACKING_FILE_NAME)
    target_jar = os.path.join(telephony_lib_dir, TARGET_JAR_NAME)
    built_jar = os.path.join(workspace_root, BUILT_JAR_REL)

    check_paths_exist({
        external_dir: "external/libphonenumber directory",
        telephony_lib_dir: "Telephony lib directory"
    })

    latest_commit, latest_commit_subject = get_latest_commit_info(external_dir)
    print(f"Latest commit in external/libphonenumber: {latest_commit} ({latest_commit_subject})")

    last_synced_commit = get_last_synced_commit(tracking_file)
    if last_synced_commit:
        print(f"Last synced commit: {last_synced_commit}")
    else:
        print("No last_synced_commit.txt found. Performing clean sync.")

    if latest_commit == last_synced_commit and not args.force:
        print("No updates found in external/libphonenumber. Jar is up to date.")
        sys.exit(0)

    build_libphonenumber(workspace_root, args.target)

    telephony_repo_dir = os.path.join(workspace_root, "packages/modules/Telephony")
    branch_name = f"update-libphonenumber-{latest_commit[:8]}"
    print(f"Creating git branch {branch_name}...")
    try:
        run_command(["repo", "abandon", branch_name, telephony_repo_dir])
    except subprocess.CalledProcessError:
        pass
    run_command(["repo", "start", branch_name, telephony_repo_dir])

    copy_jar_file(built_jar, target_jar)
    update_tracking_file(tracking_file, latest_commit)

    if args.run_tests:
        run_telephony_tests(workspace_root, args.target)

    create_git_commit(workspace_root, telephony_repo_dir, latest_commit, latest_commit_subject)

if __name__ == "__main__":
    main()
