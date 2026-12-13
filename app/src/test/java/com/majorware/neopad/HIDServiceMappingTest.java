package com.majorware.neopad;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HIDServiceMappingTest {

    @Test
    public void testButtonsAlignWithStandardHidGamepad() {
        // A, B -> bits 0, 1
        assertEquals(1 << 0, HIDService.toHidButtonsMask(1 << 0));
        assertEquals(1 << 1, HIDService.toHidButtonsMask(1 << 1));
        // X, Y -> bits 3, 4 (skipping BTN_C at bit 2)
        assertEquals(1 << 3, HIDService.toHidButtonsMask(1 << 2));
        assertEquals(1 << 4, HIDService.toHidButtonsMask(1 << 3));
        // L1, R1, L2, R2 -> bits 6, 7, 8, 9 (skipping BTN_Z at bit 5)
        assertEquals(1 << 6, HIDService.toHidButtonsMask(1 << 4));
        assertEquals(1 << 7, HIDService.toHidButtonsMask(1 << 5));
        assertEquals(1 << 8, HIDService.toHidButtonsMask(1 << 6));
        assertEquals(1 << 9, HIDService.toHidButtonsMask(1 << 7));
        // SELECT, START -> bits 10, 11 (BTN_SELECT 0x13A, BTN_START 0x13B)
        assertEquals(1 << 10, HIDService.toHidButtonsMask(1 << 8));
        assertEquals(1 << 11, HIDService.toHidButtonsMask(1 << 9));
        // L3, R3 -> bits 13, 14 (skipping BTN_MODE at bit 12)
        assertEquals(1 << 13, HIDService.toHidButtonsMask(1 << 10));
        assertEquals(1 << 14, HIDService.toHidButtonsMask(1 << 11));
    }

    @Test
    public void testDpadNeverTriggersHidButtonsOrBtnMode() {
        int allDpad = (1 << 12) | (1 << 13) | (1 << 14) | (1 << 15);
        assertEquals(0, HIDService.toHidButtonsMask(allDpad));
        assertEquals(0, HIDService.toHidButtonsMask(1 << 12)); // DPAD_UP must NOT trigger BTN_MODE
    }

    @Test
    public void testDpadToHatSwitch() {
        int up = 1 << 12;
        int down = 1 << 13;
        int left = 1 << 14;
        int right = 1 << 15;

        assertEquals(8, HIDService.toHidHatSwitch(0));
        assertEquals(0, HIDService.toHidHatSwitch(up));
        assertEquals(1, HIDService.toHidHatSwitch(up | right));
        assertEquals(2, HIDService.toHidHatSwitch(right));
        assertEquals(3, HIDService.toHidHatSwitch(down | right));
        assertEquals(4, HIDService.toHidHatSwitch(down));
        assertEquals(5, HIDService.toHidHatSwitch(down | left));
        assertEquals(6, HIDService.toHidHatSwitch(left));
        assertEquals(7, HIDService.toHidHatSwitch(up | left));
        assertEquals(8, HIDService.toHidHatSwitch(up | down));
        assertEquals(8, HIDService.toHidHatSwitch(left | right));
    }

    @Test
    public void testBleHidReportFormatAndTriggers() {
        int buttons = (1 << 0) | (1 << 6) | (1 << 7) | (1 << 12); // A + L2 + R2 + DPAD_UP
        byte[] report = BleHidService.buildBleReport(buttons, (byte) 100, (byte) -50, (byte) 25, (byte) -127);

        assertEquals(9, report.length);
        // Buttons bytes 0..1: A (bit 0), L2 (bit 8), R2 (bit 9)
        int expectedBtns = (1 << 0) | (1 << 8) | (1 << 9);
        assertEquals((byte) (expectedBtns & 0xFF), report[0]);
        assertEquals((byte) ((expectedBtns >> 8) & 0xFF), report[1]);
        // Hat switch byte 2: DPAD_UP = 0
        assertEquals((byte) 0, report[2]);
        // Axes X, Y, Rx, Ry
        assertEquals((byte) 100, report[3]);
        assertEquals((byte) -50, report[4]);
        assertEquals((byte) 25, report[5]);
        assertEquals((byte) -127, report[6]);
        // Analog triggers Brake (L2) and Accelerator (R2)
        assertEquals((byte) 0xFF, report[7]);
        assertEquals((byte) 0xFF, report[8]);

        // Neutral report has centered hat (8) and zeroed triggers
        byte[] neutral = BleHidService.buildBleReport(0, (byte) 0, (byte) 0, (byte) 0, (byte) 0);
        assertEquals((byte) 8, neutral[2]);
        assertEquals((byte) 0, neutral[7]);
        assertEquals((byte) 0, neutral[8]);
    }
}
