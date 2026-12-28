package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import lombok.Builder;

import java.util.List;

@Builder(toBuilder = true)
public record PageEntity(
        String id,
        String name,
        String route,
        String type,
        String aggregateId,
        String modelId,
        List<String> componentIds,
        String listingDataSourceType,
        String listingGatewayId,
        List<PageButtonEntity> toolbar,
        List<PageButtonEntity> bottomBar,
        List<PageTriggerEntity> triggers,
        List<PageRuleEntity> rules,
        List<PageValidationEntity> validations,
        List<PageFieldConfigEntity> fieldConfigs,
        List<PageWizardStepEntity> wizardSteps,
        List<PageButtonEntity> completionActions,
        String listingQueryServiceId,
        /** The page's content tree: Mateu layouts with components inside. */
        List<UiComponentNodeEntity> content,
        /** CRUD: what opens a row — a page (exclusive with crudDetailAppId)… */
        String crudDetailPageId,
        /** …or an app of any archetype. */
        String crudDetailAppId,
        /** CRUD: the new-record form — a page… */
        String crudCreatePageId,
        /** …or an app. */
        String crudCreateAppId,
        /** The hand-written code this page delegates to (the page is CUSTOM). */
        String customCodeId,
        /** Button groups hooked to the page's toolbar. */
        List<String> toolbarGroupIds,
        /** Button groups hooked to the page's bottom bar. */
        List<String> bottomBarGroupIds,
        /** The browser-tab favicon the page declares (path or URL). */
        String favicon,
        /** The page's {@code @Title}. */
        String title,
        /** Style preset — the name of one of mateu's {@code StyleConstants}. */
        String style
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** Free-text description — shown on hover in the editor, edited in the ficha. */
        String description,
        /**
         * The page is drawn in Mateu's visual editor: its file under {@code specs/ui/} of the model
         * (created by the first generation, never overwritten). The content keeps saying what the
         * page shows and fires. None: modux draws it from the content.
         */
        String layoutFile,
        /** FUTURE: planned, not there yet, nothing is generated for it. DEPRECATED: on its way out, generated and marked. */
        ElementState state
) implements Identifiable {

    /** Backward-compatible constructor (pre-state callers). */
    public PageEntity(String id, String name, String route, String type, String aggregateId, String modelId,
            List<String> componentIds, String listingDataSourceType, String listingGatewayId,
            List<PageButtonEntity> toolbar, List<PageButtonEntity> bottomBar, List<PageTriggerEntity> triggers,
            List<PageRuleEntity> rules, List<PageValidationEntity> validations,
            List<PageFieldConfigEntity> fieldConfigs, List<PageWizardStepEntity> wizardSteps,
            List<PageButtonEntity> completionActions, String listingQueryServiceId,
            List<UiComponentNodeEntity> content, String crudDetailPageId, String crudDetailAppId,
            String crudCreatePageId, String crudCreateAppId, String customCodeId, List<String> toolbarGroupIds,
            List<String> bottomBarGroupIds, String favicon, String title, String style, String projectId,
            String description, String layoutFile) {
        this(id, name, route, type, aggregateId, modelId, componentIds, listingDataSourceType,
                listingGatewayId, toolbar, bottomBar, triggers, rules, validations, fieldConfigs, wizardSteps,
                completionActions, listingQueryServiceId, content, crudDetailPageId, crudDetailAppId,
                crudCreatePageId, crudCreateAppId, customCodeId, toolbarGroupIds, bottomBarGroupIds, favicon,
                title, style, projectId, description, layoutFile, null);
    }

    /** Backward-compatible constructor (pre-buttonGroups callers and stores). */
    public PageEntity(String id, String name, String route, String type, String aggregateId,
                      String modelId, List<String> componentIds, String listingDataSourceType,
                      String listingGatewayId, List<PageButtonEntity> toolbar,
                      List<PageButtonEntity> bottomBar, List<PageTriggerEntity> triggers,
                      List<PageRuleEntity> rules, List<PageValidationEntity> validations,
                      List<PageFieldConfigEntity> fieldConfigs, List<PageWizardStepEntity> wizardSteps,
                      List<PageButtonEntity> completionActions, String listingQueryServiceId,
                      List<UiComponentNodeEntity> content, String crudDetailPageId,
                      String crudDetailAppId, String crudCreatePageId, String crudCreateAppId,
                      String customCodeId) {
        this(id, name, route, type, aggregateId, modelId, componentIds, listingDataSourceType,
                listingGatewayId, toolbar, bottomBar, triggers, rules, validations, fieldConfigs,
                wizardSteps, completionActions, listingQueryServiceId, content, crudDetailPageId,
                crudDetailAppId, crudCreatePageId, crudCreateAppId, customCodeId, null, null,
                null, null, null, null, null, null);
    }

    /** Backward-compatible constructor (pre-customCodeId callers and stores). */
    public PageEntity(String id, String name, String route, String type, String aggregateId,
                      String modelId, List<String> componentIds, String listingDataSourceType,
                      String listingGatewayId, List<PageButtonEntity> toolbar,
                      List<PageButtonEntity> bottomBar, List<PageTriggerEntity> triggers,
                      List<PageRuleEntity> rules, List<PageValidationEntity> validations,
                      List<PageFieldConfigEntity> fieldConfigs, List<PageWizardStepEntity> wizardSteps,
                      List<PageButtonEntity> completionActions, String listingQueryServiceId,
                      List<UiComponentNodeEntity> content, String crudDetailPageId,
                      String crudDetailAppId, String crudCreatePageId, String crudCreateAppId) {
        this(id, name, route, type, aggregateId, modelId, componentIds, listingDataSourceType,
                listingGatewayId, toolbar, bottomBar, triggers, rules, validations, fieldConfigs,
                wizardSteps, completionActions, listingQueryServiceId, content, crudDetailPageId,
                crudDetailAppId, crudCreatePageId, crudCreateAppId, null);
    }

    /** Backward-compatible constructor (pre-crud-targets callers and stores). */
    public PageEntity(String id, String name, String route, String type, String aggregateId,
                      String modelId, List<String> componentIds, String listingDataSourceType,
                      String listingGatewayId, List<PageButtonEntity> toolbar,
                      List<PageButtonEntity> bottomBar, List<PageTriggerEntity> triggers,
                      List<PageRuleEntity> rules, List<PageValidationEntity> validations,
                      List<PageFieldConfigEntity> fieldConfigs, List<PageWizardStepEntity> wizardSteps,
                      List<PageButtonEntity> completionActions, String listingQueryServiceId,
                      List<UiComponentNodeEntity> content) {
        this(id, name, route, type, aggregateId, modelId, componentIds, listingDataSourceType,
                listingGatewayId, toolbar, bottomBar, triggers, rules, validations, fieldConfigs,
                wizardSteps, completionActions, listingQueryServiceId, content, null, null, null, null);
    }

    /** Backward-compatible constructor (pre-content callers and stores). */
    public PageEntity(String id, String name, String route, String type, String aggregateId,
                      String modelId, List<String> componentIds, String listingDataSourceType,
                      String listingGatewayId, List<PageButtonEntity> toolbar,
                      List<PageButtonEntity> bottomBar, List<PageTriggerEntity> triggers,
                      List<PageRuleEntity> rules, List<PageValidationEntity> validations,
                      List<PageFieldConfigEntity> fieldConfigs, List<PageWizardStepEntity> wizardSteps,
                      List<PageButtonEntity> completionActions, String listingQueryServiceId) {
        this(id, name, route, type, aggregateId, modelId, componentIds, listingDataSourceType,
                listingGatewayId, toolbar, bottomBar, triggers, rules, validations, fieldConfigs,
                wizardSteps, completionActions, listingQueryServiceId, List.of());
    }
}
