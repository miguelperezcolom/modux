package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** A view as its file says: what it is called and what it shows. Where each thing is drawn is the editor's. */
public record ViewDocument(String viewId, String name, List<String> memberIds) {

    public List<String> memberIds() {
        return memberIds == null ? List.of() : memberIds;
    }

    /** The folder views are named from: the one that holds the model. Null when the model is not in files. */
    public static Path projectFolder(Path store) {
        return store == null ? null : store.toAbsolutePath().normalize().getParent();
    }

    /** The view in that file of the project; empty when there is none, it cannot be read or it is outside. */
    public static Optional<ViewDocument> read(Path projectFolder, String file) {
        if (projectFolder == null || file == null || !file.endsWith(ViewDocumentChecker.SUFFIX)) return Optional.empty();
        var path = projectFolder.resolve(file).normalize();
        if (!path.startsWith(projectFolder) || !Files.isRegularFile(path)) return Optional.empty();
        try {
            var view = ModelYaml.reader().readValue(path.toFile(), ViewDocument.class);
            if (view == null) return Optional.empty();
            var name = view.name() == null || view.name().isBlank() ? path.getFileName().toString().replace(ViewDocumentChecker.SUFFIX, "") : view.name();
            return Optional.of(new ViewDocument(view.viewId(), name, view.memberIds()));
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
