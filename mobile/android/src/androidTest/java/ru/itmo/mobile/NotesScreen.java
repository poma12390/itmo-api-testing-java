package ru.itmo.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ru.itmo.mobile.NotesApp.PACKAGE;
import static ru.itmo.mobile.NotesApp.TIMEOUT_MS;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import java.util.List;

final class NotesScreen {
    private static final String EDITOR_ID = "text_note_view";

    private enum NoteType {
        TEXT("type_text_note"), CHECKLIST("type_checklist");

        private final String radioId;

        NoteType(String radioId) {
            this.radioId = radioId;
        }
    }

    private final UiDevice device;

    NotesScreen(UiDevice device) {
        this.device = device;
    }

    static BySelector toolbar() {
        return resource("main_toolbar");
    }

    void createTextNote(String title) {
        createNote(title, NoteType.TEXT);
        visible(editor());
    }

    void createChecklist(String title) {
        createNote(title, NoteType.CHECKLIST);
        visible(resource("checklist_fab"));
    }

    private void createNote(String title, NoteType type) {
        click(toolbarAction("new_note"));
        visible(titleField()).setText(title);
        click(resource(type.radioId).checkable(true).enabled(true));
        click(dialogButton("button1"));
        gone(titleField());
    }

    void writeText(String text) {
        visible(editor().enabled(true)).setText(text);
        assertText(text);
    }

    void focusEditor() {
        click(editor().enabled(true));
        visible(editor().focused(true));
    }

    void assertText(String expected) {
        visible(editor().text(expected));
    }

    void openNote(String title) {
        openNotePicker();
        click(noteCard(title).clickable(true));
        gone(resource("dialog_open_note_list"));
    }

    void assertNoteList(String existingTitle, String missingTitle) {
        openNotePicker();
        visible(noteCard(existingTitle));
        gone(noteCard(missingTitle));
        click(dialogButton("button2"));
        gone(resource("dialog_open_note_list"));
    }

    private void openNotePicker() {
        click(toolbarAction("open_note"));
        visible(resource("dialog_open_note_list"));
    }

    void renameNote(String newTitle) {
        clickMenuAction("rename_note", "Rename note");
        visible(titleField()).setText(newTitle);
        click(dialogButton("button1"));
        gone(titleField());
    }

    void requestDeletion(String title) {
        clickMenuAction("delete_note", "Delete note");
        visible(resource("delete_note_description")
                .text("Are you sure you want to delete note \"" + title + "\"?")
                .hasAncestor(resource("delete_note_holder")));
    }

    void cancelDeletion() {
        click(dialogButton("button2"));
        gone(resource("delete_note_holder"));
    }

    void confirmDeletion() {
        click(dialogButton("button1"));
        gone(resource("delete_note_holder"));
    }

    void addChecklistItem(String title) {
        click(resource("checklist_fab"));
        BySelector input = resource("title_edit_text").hasAncestor(resource("dialog_holder"));
        visible(input).setText(title);
        click(dialogButton("button1"));
        gone(input);
        assertChecked(title, false);
    }

    void toggleChecklistItem(String title, boolean wasChecked) {
        click(checklistRow(title).clickable(true)
                .hasChild(resource("checklist_checkbox").checked(wasChecked)));
    }

    void expandCompletedItems(int expectedCount) {
        String label = expectedCount + (expectedCount == 1 ? " checked item" : " checked items");
        click(resource("checked_items_holder").clickable(true)
                .hasChild(resource("num_checked_items").text(label)));
    }

    void assertChecked(String title, boolean expected) {
        visible(checkbox(title).checked(expected));
    }

    private void clickMenuAction(String id, String label) {
        BySelector toolbarButton = toolbarAction(id);
        if (device.hasObject(toolbarButton)) {
            click(toolbarButton);
        } else {
            click(By.desc("More options").pkg(PACKAGE).clickable(true));
            click(resource("title").text(label));
        }
    }

    private static BySelector editor() {
        return resource(EDITOR_ID).hasAncestor(resource("view_pager"));
    }

    private static BySelector titleField() {
        return resource("locked_note_title").hasAncestor(resource("dialog_holder"));
    }

    private static BySelector toolbarAction(String id) {
        return resource(id).enabled(true).clickable(true).hasAncestor(toolbar());
    }

    private static BySelector noteCard(String title) {
        return resource("open_note_item_holder")
                .hasAncestor(resource("dialog_open_note_list"))
                .hasChild(resource("open_note_item_title").text(title));
    }

    private static BySelector checkbox(String title) {
        return resource("checklist_checkbox").checkable(true).enabled(true)
                .hasAncestor(checklistRow(title));
    }

    private static BySelector checklistRow(String title) {
        return resource("checklist_holder")
                .hasChild(resource("checklist_title").text(title));
    }

    private static BySelector dialogButton(String id) {
        return By.res("android", id).pkg(PACKAGE).enabled(true).clickable(true);
    }

    private static BySelector resource(String id) {
        return By.res(PACKAGE, id);
    }

    private void click(BySelector selector) {
        visible(selector).click();
    }

    private UiObject2 visible(BySelector selector) {
        List<UiObject2> matches = device.wait(Until.findObjects(selector), TIMEOUT_MS);
        assertTrue("No visible element for " + selector, matches != null);
        assertEquals("Expected a single visible element for " + selector, 1, matches.size());
        return matches.get(0);
    }

    private void gone(BySelector selector) {
        assertTrue("Element still visible: " + selector,
                device.wait(Until.gone(selector), TIMEOUT_MS));
    }
}
