package ru.itmo.mobile;

import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import org.junit.rules.TestWatcher;
import org.junit.runner.Description;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;

final class MobileEvidence extends TestWatcher {
    private static final String TAG = "NotesE2E";

    private final UiDevice device;
    private String testName;

    MobileEvidence(UiDevice device) {
        this.device = device;
    }

    @Override
    protected void starting(Description description) {
        testName = description.getMethodName();
        Log.i(TAG, testName + " START");
    }

    void checkpoint(String label) throws IOException {
        saveScreenshot(label);
        Log.i(TAG, testName + " CHECKPOINT " + label);
    }

    @Override
    protected void succeeded(Description description) {
        collect("passed.png", () -> saveScreenshot("passed"));
        Log.i(TAG, testName + " PASS");
    }

    @Override
    protected void failed(Throwable failure, Description description) {
        Log.e(TAG, testName + " FAIL", failure);
        collect("failure.png", () -> saveScreenshot("failure"));
        collect("hierarchy.xml", () -> device.dumpWindowHierarchy(file("hierarchy.xml")));
        collect("failure.txt", () -> {
            try (PrintWriter output = new PrintWriter(file("failure.txt"), "UTF-8")) {
                failure.printStackTrace(output);
            }
        });
    }

    private void saveScreenshot(String label) throws IOException {
        if (!device.takeScreenshot(file(label + ".png"))) {
            throw new IOException("Could not capture screen: " + label);
        }
    }

    private File file(String name) throws IOException {
        String additionalOutput = InstrumentationRegistry.getArguments()
                .getString("additionalTestOutputDir");
        File root = additionalOutput == null
                ? InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir()
                : new File(additionalOutput);
        File directory = new File(root, testName);
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Could not create " + directory);
        }
        return new File(directory, name);
    }

    private void collect(String name, EvidenceWriter writer) {
        try {
            writer.write();
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, testName + " could not save " + name, error);
        }
    }

    private interface EvidenceWriter {
        void write() throws IOException;
    }
}
