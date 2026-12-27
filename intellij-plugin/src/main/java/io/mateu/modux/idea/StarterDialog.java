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

/** Review the project before creating any files. The artifact and catalog share a stable slug. */
final class StarterDialog extends DialogWrapper {
    private final JBTextField name;
    private final JBTextField group = new JBTextField("com.example");
    private final JBTextField pkg;
    private final JBCheckBox formatting = new JBCheckBox(tr(
            "Enable Java formatting in .mvn/jvm.config (JDK 21 compiler exports)",
            "Activar formato Java en .mvn/jvm.config (exportaciones del compilador JDK 21)"));
    private final boolean addPom;
    private final boolean canConfigure;

    StarterDialog(Project project, String directory, boolean addPom, boolean canConfigure) {
        super(project);
        this.addPom = addPom;
        this.canConfigure = canConfigure;
        name = new JBTextField(directory, 32);
        pkg = new JBTextField(NewCatalogAction.defaultPackage(ModuxActionSupport.slug(directory)));
        setTitle(tr("New Modux Model", "Nuevo modelo Modux"));
        setOKButtonText(tr("Create model", "Crear modelo"));
        init();
    }

    @Override protected JComponent createCenterPanel() {
        var form = FormBuilder.createFormBuilder()
                .addLabeledComponent(tr("Project name", "Nombre del proyecto"), name);
        if (addPom) form.addLabeledComponent(tr("Maven group", "Grupo Maven"), group);
        form.addLabeledComponent(tr("Java package", "Paquete Java"), pkg);
        if (addPom && canConfigure) form.addComponent(formatting);
        return form.getPanel();
    }

    @Override protected @Nullable ValidationInfo doValidate() {
        if (projectName().isBlank()) return new ValidationInfo(tr("Enter a name", "Introduce un nombre"), name);
        if (addPom && !validGroup(groupId())) return new ValidationInfo(tr("Invalid Maven group", "Grupo Maven no válido"), group);
        if (!validPackage(packageName())) return new ValidationInfo(tr("Invalid Java package", "Paquete Java no válido"), pkg);
        return null;
    }

    static boolean validGroup(String group) {
        return group.matches("[a-zA-Z0-9_][a-zA-Z0-9_.-]*") && !group.endsWith(".") && !group.contains("..");
    }

    static boolean validPackage(String pkg) {
        return pkg.matches("[a-zA-Z_][a-zA-Z0-9_.]*") && SourceVersion.isName(pkg);
    }

    String projectName() { return name.getText().strip(); }
    String groupId() { return group.getText().strip(); }
    String packageName() { return pkg.getText().strip(); }
    boolean formatJava() { return addPom && canConfigure && formatting.isSelected(); }
}
