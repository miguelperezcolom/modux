package io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate;

/** Import an ArchiMate model (Archi's .archimate or the Open Group exchange format) into the catalog. */
public record ImportArchimateCommand(String filePath) {}
