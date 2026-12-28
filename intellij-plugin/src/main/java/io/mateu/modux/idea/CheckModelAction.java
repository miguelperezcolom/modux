package io.mateu.modux.idea;

import com.intellij.analysis.problemsView.toolWindow.ProblemsViewToolWindowUtils;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindowManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tools → Check Modux Model: the same check as the editor's, without opening a view. */
public final class CheckModelAction extends AnAction {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent event) {
        event.getPresentation().setEnabledAndVisible(event.getProject() != null && catalog(event) != null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        var project = event.getProject();
        var catalog = catalog(event);
        if (project == null || catalog == null) return;
        ModuxRunner.check(project, catalog, report -> ApplicationManager.getApplication().invokeLater(() -> {
            var window = ToolWindowManager.getInstance(project).getToolWindow("Problems View");
            if (window == null || report == null || ModelProblems.of(project).none(catalog)) return;
            window.activate(() -> {
                try {
                    ProblemsViewToolWindowUtils.selectProjectErrorsTab(project);
                } catch (LinkageError otherVersion) {
                    // the window is open; the tab is one click away
                }
            });
        }, project.getDisposed()));
    }

    /** The model of what is selected; the project's when that is of none. */
    private static @Nullable VirtualFile catalog(AnActionEvent event) {
        var dir = ModuxActionSupport.targetDir(event);
        var near = dir == null ? null : ElementCode.modelIn(dir);
        if (near != null) return near;
        var base = com.intellij.openapi.project.ProjectUtil.guessProjectDir(event.getProject());
        return base == null ? null : ElementCode.modelIn(base);
    }
}
