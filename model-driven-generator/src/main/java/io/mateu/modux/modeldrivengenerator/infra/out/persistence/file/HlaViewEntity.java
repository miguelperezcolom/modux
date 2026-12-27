package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A view an HLA shows, and what the reader has to see in it. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record HlaViewEntity(
        /** Its file, from the folder of the project: {@code views/payment.modux-view.yaml}. A copied view keeps its id, so the id would not say which. */
        String view,
        String comment) {
}
