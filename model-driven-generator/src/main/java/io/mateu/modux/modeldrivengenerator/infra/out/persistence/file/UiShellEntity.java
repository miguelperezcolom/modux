package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

public record UiShellEntity(
        String id,
        String name,
        String title,
        String appVariant,
        List<String> serviceIds,
        String url,
        String deploymentType,
        String cdnProvider,
        String cdnSiteId,
        String bucketProvider,
        String bucketName,
        String bucketRegion,
        String deploymentServiceId,
        /**
         * The Mateu renderer the shell (and the services it federates) is drawn with: VAADIN (default),
         * ORACLE_REDWOOD, SALESFORCE_SLDS, SAP_UI5 / SAP_FIORI, GITHUB_PRIMER.
         */
        String designSystem,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** COMPACT condenses every screen of the shell (Mateu's app-wide density); null = the default. */
        String density
) implements Identifiable {

    /** Backward-compatible constructor (pre-density callers). */
    public UiShellEntity(String id, String name, String title, String appVariant, List<String> serviceIds,
                         String url, String deploymentType, String cdnProvider, String cdnSiteId,
                         String bucketProvider, String bucketName, String bucketRegion,
                         String deploymentServiceId, String designSystem, String projectId) {
        this(id, name, title, appVariant, serviceIds, url, deploymentType, cdnProvider, cdnSiteId,
                bucketProvider, bucketName, bucketRegion, deploymentServiceId, designSystem, projectId, null);
    }
}
