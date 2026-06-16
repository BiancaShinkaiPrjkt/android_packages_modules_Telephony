# Update Libphonenumber Script

## Description

`update_libphonenumber.py` automates the process of syncing the precompiled `libphonenumber-platform-nogeocoder.jar` binary inside `packages/modules/Telephony` with the latest commit from `external/libphonenumber`.

It performs the following steps:

1. Checks the latest commit in `external/libphonenumber`.
2. Compares it against `last_synced_commit.txt`.
3. Builds the new jar file if an update is found (or if forced).
4. Creates a new repo branch and copies the compiled jar over.
5. Updates the tracking file.
6. Run the TelephonyModuleTests
7. Automatically creates and uploads a Gerrit CL.

## Example Usage

Run the script from anywhere within your Android workspace (it will auto-detect the root directory):

```bash
python3 packages/modules/Telephony/libs/libphonenumber/tools/update_libphonenumber.py --target <device_name>-trunk_staging-eng --run-tests
```

## Arguments

- `--target`: (Required) Lunch target to build with (e.g., `<device_name>-trunk_staging-eng`).
- `--force`: Force build and update even if no new commits are found in `external/libphonenumber`.
- `--run-tests`: Runs `TelephonyModuleTests` using `atest` after building and updating the jar.
- `--workspace`: Path to the Android workspace root. If omitted, the script will attempt to auto-detect it by looking for `build/envsetup.sh` in parent directories.

## `temp_commit_msg.txt`

The `temp_commit_msg.txt` file is generated automatically by the script to temporarily store the generated commit message (which includes the synced commit hash and external commit subject). The script passes this file to `git commit -F temp_commit_msg.txt` to create the commit before the CL is uploaded. Once the script finishes (whether it succeeds or fails), this temporary file is deleted.
