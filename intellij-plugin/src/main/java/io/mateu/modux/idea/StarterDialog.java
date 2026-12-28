package io.mateu.modux.idea;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import org.jetbrains.annotations.Nullable;

import javax.lang.model.SourceVersion;
import javax.swing.JComponent;

import static io.mateu.modux.idea.ModuxActionSupport.tr;

/** Everything about the new model in one dialog, before creating any files. The artifact and catalog share a stable slug. */
final class StarterDialog extends DialogWrapper {
    private final JBTextField name;
    private final JBTextField group = new JBTextField("com.example");
    private final JBTextField pkg;
    private final JBCheckBox formatting = new JBCheckBox(tr(
            "Enable Java formatting in .mvn/jvm.config (JDK 21 compiler exports)",
            "Activar formato Java en .mvn/jvm.config (exportaciones del compilador JDK 21)"));
    private final JBCheckBox maven = new JBCheckBox(tr(
            "Add a Maven project (pom.xml), to check, generate and run",
            "Añadir un proyecto Maven (pom.xml), para comprobar, generar y ejecutar"), true);
    private final JBCheckBox view = new JBCheckBox(tr("Open a first view", "Abrir una primera vista"), true);
    private final boolean canAddPom;
    private final boolean canConfigure;

    StarterDialog(Project project, String directory, boolean canAddPom, boolean canConfigure) {
        super(project);
        this.canAddPom = canAddPom;
        this.canConfigure = canConfigure;
        name = new JBTextField(directory, 32);
        pkg = new JBTextField(NewCatalogAction.defaultPackage(ModuxActionSupport.slug(directory)));
        setTitle(tr("New Modux Model", "Nuevo modelo Modux"));
        setOKButtonText(tr("Create model", "Crear modelo"));
        maven.addActionListener(event -> followMaven());
        init();
    }

    @Override protected JComponent createCenterPanel() {
        var form = FormBuilder.createFormBuilder()
                .addLabeledComponent(tr("Project name", "Nombre del proyecto"), name);
        form.addLabeledComponent(tr("Java package", "Paquete Java"), pkg);
        if (canAddPom) {
            form.addComponent(maven).addLabeledComponent(tr("Maven group", "Grupo Maven"), group);
            if (canConfigure) form.addComponent(formatting);
        }
        form.addComponent(view);
        return form.getPanel();
    }

    /** What only goes in the Maven project is asked only with one. */
    private void followMaven() {
        group.setEnabled(maven.isSelected());
        formatting.setEnabled(maven.isSelected());
    }

    @Override protected @Nullable ValidationInfo doValidate() {
        if (projectName().isBlank()) return new ValidationInfo(tr("Enter a name", "Introduce un nombre"), name);
        if (addPom() && !validGroup(groupId())) return new ValidationInfo(tr("Invalid Maven group", "Grupo Maven no válido"), group);
        if (!validPackage(packageName())) return new ValidationInfo(tr("Invalid Java package", "Paquete Java no válido"), pkg);
        return null;
    }

    static boolean validGroup(String group) {
        return group.matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]*") && !group.endsWith(".") && !group.contains("..");
    }

    static boolean validPackage(String pkg) {
        return pkg.matches("[a-zA-Z_][a-zA-Z0-9_.]*") && SourceVersion.isName(pkg);
    }

    void choose(boolean withMaven, boolean withView) {
        maven.setSelected(withMaven);
        view.setSelected(withView);
        followMaven();
    }

    String projectName() { return name.getText().strip(); }
    String groupId() { return group.getText().strip(); }
    String packageName() { return pkg.getText().strip(); }
    boolean addPom() { return canAddPom && maven.isSelected(); }
    boolean openView() { return view.isSelected(); }
    boolean formatJava() { return addPom() && canConfigure && formatting.isSelected(); }
}
