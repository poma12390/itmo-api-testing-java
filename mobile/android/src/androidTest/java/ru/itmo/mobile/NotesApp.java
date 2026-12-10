package ru.itmo.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.Build;

import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;

import java.io.IOException;

final class NotesApp {
    static final String PACKAGE = "org.fossify.notes";
    static final long TIMEOUT_MS = 10_000;

    private final UiDevice device;

    NotesApp(UiDevice device) {
        this.device = device;
    }

    void startWithEmptyStorage() throws IOException {
        assertTrue("Run on a dedicated Android emulator",
                "ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE));
        assertEquals("pm clear for " + PACKAGE, "Success",
                device.executeShellCommand("pm clear " + PACKAGE).trim());
        launch();
    }

    void sendToHomeScreen() {
        assertTrue("Android did not accept the Home key", device.pressHome());
        assertTrue("Notes is still visible after Home",
                device.wait(Until.gone(NotesScreen.toolbar()), TIMEOUT_MS));
    }

    void launch() throws IOException {
        String result = device.executeShellCommand(
                "am start -W -n " + PACKAGE + "/.activities.MainActivity");
        assertTrue(result, result.contains("Status: ok"));
        assertTrue("Notes toolbar did not appear",
                device.wait(Until.hasObject(NotesScreen.toolbar()), TIMEOUT_MS));
    }

    void restartProcess() throws IOException {
        device.executeShellCommand("am force-stop " + PACKAGE);
        assertTrue("Notes is still visible after force-stop",
                device.wait(Until.gone(NotesScreen.toolbar()), TIMEOUT_MS));
        launch();
    }
}
