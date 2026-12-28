package io.mateu.modux.idea;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.fileEditor.OpenFileDescriptor;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.ui.SimpleListCellRenderer;
import com.intellij.util.concurrency.AppExecutorUtil;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import static io.mateu.modux.idea.ModuxActionSupport.tr;

/** From an element of the model to its classes, and from a class to its element. */
final class ElementCodeActions {

    private ElementCodeActions() {}

    /** On a class, or on the YAML of an element: shows the element in a view. */
    public static final class ShowElement extends AnAction {

        @Override
        public @NotNull ActionUpdateThread getActionUpdateThread() {
            return ActionUpdateThread.BGT;
        }

        @Override
        public void update(@NotNull AnActionEvent event) {
            event.getPresentation().setEnabledAndVisible(event.getProject() != null && !found(event).isEmpty());
        }

        @Override
        public void actionPerformed(@NotNull AnActionEvent event) {
            var project = event.getProject();
            if (project == null) return;
            var file = event.getData(CommonDataKeys.VIRTUAL_FILE);
            ReadAction.nonBlocking(() -> file == null || !file.isValid() ? List.<ModelElements.Element>of() : ElementCode.elementsOf(project, file))
                    .inSmartMode(project).expireWith(project)
                    .finishOnUiThread(ModalityState.nonModal(), elements -> choose(project, tr("Which element?", "¿Qué elemento?"), elements,
                            element -> element.name() + "  ·  " + ModelElements.kind(element.type()) + "  ·  " + element.id(),
                            element -> ElementSearch.show(project, element, true)))
                    .submit(AppExecutorUtil.getAppExecutorService());
        }

        private static List<ModelElements.Element> found(AnActionEvent event) {
            var file = event.getData(CommonDataKeys.VIRTUAL_FILE);
            return file == null || file.isDirectory() || DumbService.isDumb(event.getProject()) ? List.of() : ElementCode.elementsOf(event.getProject(), file);
        }
    }

    /** From the diagram: the classes of the element kept in {@code file}. */
    static void openCode(Project project, VirtualFile file) {
        ReadAction.nonBlocking(() -> {
            var element = file.isValid() ? ModelElements.of(file) : null;
            return element == null ? List.<Source>of() : ElementCode.codeOf(project, element).stream()
                    .map(source -> new Source(source, ElementCode.place(project, source), ElementCode.byHand(source))).toList();
        }).inSmartMode(project).expireWith(project).finishOnUiThread(ModalityState.nonModal(), sources -> {
            if (sources.isEmpty()) {
                NotificationGroupManager.getInstance().getNotificationGroup("Modux").createNotification(tr(
                        "There are no classes of this element yet. Generate the code first (Run).",
                        "Todavía no hay clases de este elemento. Genera antes el código (Ejecutar)."), NotificationType.INFORMATION).notify(project);
                return;
            }
            choose(project, tr("Its code", "Su código"), sources,
                    source -> source.file.getNameWithoutExtension() + (source.byHand ? tr("  ·  written by hand", "  ·  escrito a mano") : "") + "  ·  " + source.place,
                    source -> new OpenFileDescriptor(project, source.file).navigate(true));
        }).submit(AppExecutorUtil.getAppExecutorService());
    }

    private record Source(VirtualFile file, String place, boolean byHand) {}

    /** One is opened; among several, the person chooses, and can type to find it. */
    private static <T> void choose(Project project, String title, List<T> options, Function<T, String> says, Consumer<T> chosen) {
        if (options.size() == 1) chosen.accept(options.getFirst());
        if (options.size() < 2) return;
        JBPopupFactory.getInstance().createPopupChooserBuilder(options).setTitle(title)
                .setRenderer(SimpleListCellRenderer.create((label, option, index) -> {
                    label.setText(says.apply(option));
                    label.setIcon(option instanceof Source ? AllIcons.FileTypes.Java : AllIcons.FileTypes.Diagram);
                }))
                .setNamerForFiltering(says::apply).setItemChosenCallback(chosen::accept)
                .createPopup().showCenteredInCurrentWindow(project);
    }
}
