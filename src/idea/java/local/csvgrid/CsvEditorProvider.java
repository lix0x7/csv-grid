package local.csvgrid;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.event.DocumentEvent;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.UserDataHolderBase;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;

public final class CsvEditorProvider implements FileEditorProvider, DumbAware {
    private static final String EDITOR_ID = "local.csvgrid.editor";

    @Override public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
        return !file.isDirectory() && "csv".equalsIgnoreCase(file.getExtension()) && !file.getFileType().isBinary();
    }

    @Override public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
        return new Editor(project, file);
    }

    @Override public @NotNull String getEditorTypeId() { return EDITOR_ID; }

    @Override public @NotNull FileEditorPolicy getPolicy() { return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR; }

    // IDEA 会优先恢复历史页签。仅在打开文件时选中表格，保留后续的手动切换。
    public static final class OnOpen implements FileEditorManagerListener {
        @Override public void fileOpened(@NotNull FileEditorManager manager, @NotNull VirtualFile file) {
            if (!"csv".equalsIgnoreCase(file.getExtension()) || manager.getSelectedEditor(file) instanceof Editor) return;
            for (FileEditor candidate : manager.getEditors(file)) {
                if (candidate instanceof Editor editor && editor.grid != null) {
                    manager.setSelectedEditor(file, EDITOR_ID);
                    return;
                }
            }
        }
    }

    private static final class Editor extends UserDataHolderBase implements DocumentsEditor, DumbAware, CsvGrid.Source {
        private final Project project;
        private final VirtualFile file;
        private final FileDocumentManager manager = FileDocumentManager.getInstance();
        private final Document document;
        private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
        private final CsvGrid grid;
        private final JComponent component;
        private boolean writing, active, disposed, modified;

        Editor(Project project, VirtualFile file) {
            this.project = project;
            this.file = file;
            document = manager.getDocument(file);
            if (document == null || manager.isPartialPreviewOfALargeFile(document)) {
                grid = null;
                component = new JLabel("IDEA 未加载完整文件，无法在表格中编辑", SwingConstants.CENTER);
                return;
            }
            grid = new CsvGrid(this);
            component = grid;
            modified = isModified();
            document.addDocumentListener(new DocumentListener() {
                @Override public void documentChanged(@NotNull DocumentEvent event) {
                    if (writing) return;
                    SwingUtilities.invokeLater(() -> {
                        if (disposed) return;
                        updateModified();
                        if (active) grid.reload(90);
                    });
                }
            }, this);
            ApplicationManager.getApplication().getMessageBus().connect(this)
                    .subscribe(FileDocumentManagerListener.TOPIC, new FileDocumentManagerListener() {
                        @Override public void beforeAllDocumentsSaving() {
                            if (active && SwingUtilities.isEventDispatchThread()) grid.table.commit();
                        }

                        @Override public void beforeDocumentSaving(@NotNull Document doc) {
                            if (doc == document) SwingUtilities.invokeLater(() -> {
                                if (!disposed) updateModified();
                            });
                        }
                    });
        }

        private void updateModified() {
            boolean old = modified;
            modified = isModified();
            changes.firePropertyChange(FileEditor.getPropModified(), old, modified);
        }

        @Override public void dispatch(Runnable action) {
            ApplicationManager.getApplication().invokeLater(action, ModalityState.nonModal(), project.getDisposed());
        }

        @Override public long stamp() { return document.getModificationStamp(); }
        @Override public CharSequence snapshot() { return document.getImmutableCharSequence(); }

        // 使用原文档的写命令，保留 IDE 的撤销栈、编码和文件换行策略。
        @Override public boolean replace(long expected, Csv.Patch patch) {
            if (disposed || project.isDisposed() || expected != stamp() || !manager.requestWriting(document, project))
                return false;
            boolean[] saved = {false};
            WriteCommandAction.runWriteCommandAction(project, "编辑 CSV", null, () -> {
                if (expected != stamp() || !document.isWritable()) return;
                writing = true;
                try {
                    document.replaceString(patch.start(), patch.end(), patch.text());
                    saved[0] = true;
                } finally {
                    writing = false;
                }
            });
            updateModified();
            return saved[0];
        }

        @Override public void selectNotify() {
            active = true;
            if (grid != null) grid.activate();
        }

        @Override public void deselectNotify() {
            active = false;
            if (grid != null) grid.table.commit();
        }

        @Override public void dispose() {
            disposed = true;
            if (grid != null) grid.close();
        }

        @Override public @NotNull Document[] getDocuments() {
            return document == null ? Document.EMPTY_ARRAY : new Document[]{document};
        }
        @Override public @NotNull VirtualFile getFile() { return file; }
        @Override public @NotNull JComponent getComponent() { return component; }
        @Override public JComponent getPreferredFocusedComponent() { return grid == null ? component : grid.table; }
        @Override public @NotNull String getName() { return "CSV 表格"; }
        @Override public void setState(@NotNull FileEditorState state) {}
        @Override public boolean isModified() { return document != null && manager.isDocumentUnsaved(document); }
        @Override public boolean isValid() { return !disposed && file.isValid(); }
        @Override public void addPropertyChangeListener(@NotNull PropertyChangeListener l) { changes.addPropertyChangeListener(l); }
        @Override public void removePropertyChangeListener(@NotNull PropertyChangeListener l) { changes.removePropertyChangeListener(l); }
    }
}
