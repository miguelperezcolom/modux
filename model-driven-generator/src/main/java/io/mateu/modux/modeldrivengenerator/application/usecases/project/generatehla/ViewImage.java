package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.xml.stream.XMLInputFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** The image the editor leaves next to a view, and what the view showed then: each id with its name. */
record ViewImage(Path file, Map<String, String> shows) {

    /** Null when that view has none. One that does not say what it shows counts as out of date. */
    static ViewImage of(Path view) {
        var file = view.resolveSibling(view.getFileName().toString().replaceFirst("\\.yaml$", "") + ".svg");
        if (!Files.isRegularFile(file)) return null;
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try (var in = Files.newInputStream(file)) {
            var xml = factory.createXMLStreamReader(in);
            xml.nextTag();
            var shows = xml.getAttributeValue(null, "data-shows");
            return new ViewImage(file, shows == null ? null : new ObjectMapper().readValue(shows, new TypeReference<>() { }));
        } catch (Exception e) {
            return new ViewImage(file, null);
        }
    }
}
