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

package com.android.internal.telephony.ons;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import android.os.Parcel;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.SubscriptionInfo;
import android.telephony.UiccCardInfo;
import android.telephony.UiccPortInfo;

import java.util.List;

final class ONSTestUtils {
    private ONSTestUtils() {}

    static SubscriptionInfo createMockSubInfo(int id) {
        return createMockSubInfo(id, 0, null, null, false, false, 0, 0);
    }

    static SubscriptionInfo createMockSubInfo(int id, int simSlotIndex, String mcc, String mnc,
            boolean embedded, boolean opportunistic, int carrierId, int portIndex) {
        SubscriptionInfo mockSub = mock(SubscriptionInfo.class);
        doReturn(id).when(mockSub).getSubscriptionId();
        doReturn(simSlotIndex).when(mockSub).getSimSlotIndex();
        doReturn(mcc).when(mockSub).getMccString();
        doReturn(mnc).when(mockSub).getMncString();
        doReturn(embedded).when(mockSub).isEmbedded();
        doReturn(opportunistic).when(mockSub).isOpportunistic();
        doReturn(carrierId).when(mockSub).getCarrierId();
        doReturn(portIndex).when(mockSub).getPortIndex();
        doReturn(0).when(mockSub).getCardId();
        doReturn(false).when(mockSub).isGroupDisabled();
        doReturn(null).when(mockSub).getGroupUuid();
        return mockSub;
    }

    private static void writeString8(Parcel parcel, String val) {
        try {
            java.lang.reflect.Method m = Parcel.class.getMethod("writeString8", String.class);
            m.invoke(parcel, val);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static UiccPortInfo createMockPortInfo(String iccId, int portIndex, int physicalSlotIndex,
            boolean isActive) {
        Parcel parcel = Parcel.obtain();
        writeString8(parcel, iccId);
        parcel.writeInt(portIndex);
        parcel.writeInt(physicalSlotIndex);
        parcel.writeBoolean(isActive);
        parcel.setDataPosition(0);
        UiccPortInfo portInfo = UiccPortInfo.CREATOR.createFromParcel(parcel);
        parcel.recycle();
        return portInfo;
    }

    static UiccCardInfo createMockCardInfo(boolean isEuicc, int cardId, String eid,
            int physicalSlotIndex, boolean isRemovable, boolean isMultipleEnabledProfilesSupported,
            List<UiccPortInfo> portInfos) {
        Parcel parcel = Parcel.obtain();
        parcel.writeBoolean(isEuicc);
        parcel.writeInt(cardId);
        writeString8(parcel, eid);
        writeString8(parcel, null); // iccId
        parcel.writeInt(physicalSlotIndex);
        parcel.writeBoolean(isRemovable);
        parcel.writeBoolean(isMultipleEnabledProfilesSupported);
        parcel.writeTypedList(portInfos);
        parcel.writeBoolean(false); // iccIdAccessRestricted
        parcel.setDataPosition(0);
        UiccCardInfo cardInfo = UiccCardInfo.CREATOR.createFromParcel(parcel);
        parcel.recycle();
        return cardInfo;
    }

    static CellInfoLte createMockCellInfoLte(String mcc, String mnc, int ci, int pci, int tac) {
        CellInfoLte mockCellInfo = mock(CellInfoLte.class);
        CellIdentityLte mockCellIdentity = mock(CellIdentityLte.class);
        doReturn(mcc).when(mockCellIdentity).getMccString();
        doReturn(mnc).when(mockCellIdentity).getMncString();
        doReturn(ci).when(mockCellIdentity).getCi();
        doReturn(pci).when(mockCellIdentity).getPci();
        doReturn(tac).when(mockCellIdentity).getTac();
        doReturn(mockCellIdentity).when(mockCellInfo).getCellIdentity();

        CellSignalStrengthLte mockSignalStrength = mock(CellSignalStrengthLte.class);
        doReturn(-100).when(mockSignalStrength).getRsrp();
        doReturn(mockSignalStrength).when(mockCellInfo).getCellSignalStrength();

        return mockCellInfo;
    }

    static CellInfoNr createMockCellInfoNr(String mcc, String mnc, int pci, int tac, long nci) {
        CellInfoNr mockCellInfo = mock(CellInfoNr.class);
        CellIdentityNr mockCellIdentity = mock(CellIdentityNr.class);
        doReturn(mcc).when(mockCellIdentity).getMccString();
        doReturn(mnc).when(mockCellIdentity).getMncString();
        doReturn(pci).when(mockCellIdentity).getPci();
        doReturn(tac).when(mockCellIdentity).getTac();
        doReturn(nci).when(mockCellIdentity).getNci();
        doReturn(mockCellIdentity).when(mockCellInfo).getCellIdentity();

        CellSignalStrengthNr mockSignalStrength = mock(CellSignalStrengthNr.class);
        doReturn(-100).when(mockSignalStrength).getSsRsrp();
        doReturn(mockSignalStrength).when(mockCellInfo).getCellSignalStrength();

        return mockCellInfo;
    }
}
