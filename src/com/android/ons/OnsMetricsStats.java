/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.ons;

import static com.android.ons.OnsStatsLog.*;

/**
 * Helper class for logging ONS telemetry metrics using auto-generated OnsStatsLog.
 */
public class OnsMetricsStats {

    // Constants matching atoms.proto enums for OnsPreferredSubSwitch
    public static final int PREFER_SWITCH_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_UNKNOWN;
    public static final int PREFER_SWITCH_SUCCESS =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_SUCCESS;
    public static final int PREFER_SWITCH_VALIDATION_FAILED =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_VALIDATION_FAILED;
    public static final int PREFER_SWITCH_INACTIVE_SUB =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_INACTIVE_SUB;
    public static final int PREFER_SWITCH_PERMISSION_DENIED =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_PERMISSION_DENIED;
    public static final int PREFER_SWITCH_TIMEOUT =
            ONS_PREFERRED_SUB_SWITCH__RESULT_CODE__PREFER_SWITCH_TIMEOUT;

    // Constants matching atoms.proto enums for CallerType
    public static final int CALLER_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_UNKNOWN;
    public static final int CALLER_CARRIER_APP =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_CARRIER_APP;
    public static final int CALLER_SYSTEM =
            ONS_PREFERRED_SUB_SWITCH__CALLER_TYPE__CALLER_SYSTEM;

    // Constants matching atoms.proto enums for SwitchDirection
    public static final int DIRECTION_UNKNOWN =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_UNKNOWN;
    public static final int DIRECTION_SET_PREFERRED =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_SET_PREFERRED;
    public static final int DIRECTION_CLEAR_PREFERRED =
            ONS_PREFERRED_SUB_SWITCH__DIRECTION__DIRECTION_CLEAR_PREFERRED;

    /**
     * Logs OnsPreferredSubSwitch atom.
     */
    public static void logPreferredSubSwitch(
            int resultCode,
            int callerType,
            int direction,
            boolean isValidationRequested,
            int carrierId,
            long latencyMillis,
            long validationLatencyMillis) {
        write(
                ONS_PREFERRED_SUB_SWITCH,
                resultCode,
                callerType,
                direction,
                isValidationRequested,
                carrierId,
                latencyMillis,
                validationLatencyMillis);
    }
}
