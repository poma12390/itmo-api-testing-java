package ru.itmo.mobile;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class NotesUiTest {
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private final NotesApp app = new NotesApp(device);
    private final NotesScreen notes = new NotesScreen(device);

    @Rule
    public final MobileEvidence evidence = new MobileEvidence(device);

    @Before
    public void startWithEmptyStorage() throws IOException {
        app.startWithEmptyStorage();
    }

    @Test
    public void keepsSeparateNotesWithSimilarTitlesAfterRestart() throws IOException {
        String title = "Release plan";
        String backup = "Release plan backup";
        String plan = "Релиз «Север»\nСборка 42";
        String backupPlan = "Rollback rehearsal\nKeep build 41";

        notes.createTextNote(title);
        notes.writeText(plan);
        notes.createTextNote(backup);
        notes.writeText(backupPlan);
        notes.openNote(title);
        notes.assertText(plan);

        app.restartProcess();
        notes.openNote(backup);
        notes.assertText(backupPlan);
        notes.openNote(title);
        notes.assertText(plan);
    }

    @Test
    public void preservesBodyWhenRenamingNote() throws IOException {
        String oldTitle = "Журнал релиза";
        String newTitle = "Журнал релиза — декабрь";
        String body = "Согласование завершено";

        notes.createTextNote(oldTitle);
        notes.writeText(body);
        notes.renameNote(newTitle);

        app.restartProcess();
        notes.assertNoteList(newTitle, oldTitle);
        notes.openNote(newTitle);
        notes.assertText(body);
    }

    @Test
    public void keepsNoteOnCancelAndRemovesOnlyConfirmedNote() throws IOException {
        String target = "Review draft";
        String control = "Review draft backup";
        String targetText = "Draft text";
        String controlText = "Keep this copy";

        notes.createTextNote(control);
        notes.writeText(controlText);
        notes.createTextNote(target);
        notes.writeText(targetText);

        notes.requestDeletion(target);
        evidence.checkpoint("delete-confirmation");
        notes.cancelDeletion();
        notes.assertText(targetText);
        notes.openNote(target);
        notes.assertText(targetText);

        notes.requestDeletion(target);
        notes.confirmDeletion();
        app.restartProcess();
        notes.assertNoteList(control, target);
        notes.openNote(control);
        notes.assertText(controlText);
    }

    @Test
    public void persistsOnlySelectedChecklistItem() throws IOException {
        String title = "Release checklist";
        String selected = "Verify build";
        String control = "Verify build signature";

        notes.createChecklist(title);
        notes.addChecklistItem(selected);
        notes.addChecklistItem(control);
        notes.toggleChecklistItem(selected, false);
        notes.expandCompletedItems(1);
        notes.assertChecked(selected, true);
        notes.assertChecked(control, false);

        app.restartProcess();
        notes.openNote(title);
        notes.expandCompletedItems(1);
        notes.assertChecked(selected, true);
        notes.assertChecked(control, false);
    }

    @Test
    public void autosavesDraftWhenInterruptedByHome() throws IOException {
        String title = "Interrupted draft";
        String draft = "Сверить список\nи отправить отчёт";

        notes.createTextNote(title);
        notes.focusEditor();
        notes.writeText(draft);
        evidence.checkpoint("editing");

        app.sendToHomeScreen();
        evidence.checkpoint("launcher");
        app.launch();
        notes.assertText(draft);
        evidence.checkpoint("resumed");

        app.restartProcess();
        notes.openNote(title);
        notes.assertText(draft);
    }
}
