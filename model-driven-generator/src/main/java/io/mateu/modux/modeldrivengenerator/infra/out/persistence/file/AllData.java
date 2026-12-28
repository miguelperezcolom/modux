package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

public record AllData(
        List<ProjectEntity> projects,
        /** How the project is deployed — providers, environments, tenancy. */
        List<DeploymentEntity> deployments,
        List<ServiceEntity> services,
        List<BoundedContextEntity> boundedContexts,
        List<AggregateEntity> aggregates,
        List<EntityEntity> entities,
        List<ValueObjectEntity> valueObjects,
        List<InvariantEntity> invariants,
        List<DomainEventEntity> domainEvents,
        List<UseCaseEntity> useCases,
        List<ModelEntity> models,
        List<GatewayEntity> gateways,
        List<ModelMappingEntity> modelMappings,
        List<SagaEntity> sagas,
        List<ProjectionEntity> projections,
        List<SubscriptionEntity> subscriptions,
        List<ScheduledTriggerEntity> scheduledTriggers,
        List<BusinessRuleEntity> businessRules,
        List<RoleEntity> roles,
        List<PageEntity> pages,
        List<UiAdapterEntity> uiAdapters,
        List<UiShellEntity> uiShells,
        List<ComponentEntity> components,
        List<BddScenarioEntity> bddScenarios,
        List<EnumEntity> enums,
        List<QueryServiceEntity> queryServices,
        List<IntegrationEventEntity> integrationEvents,
        List<ReadModelEntity> readModels,
        List<FlowEntity> flows,
        List<ProcessEntity> processes,
        List<DecisionEntity> decisions,
        List<ViewEntity> views,
        List<DiagramEntity> diagrams,
        List<DomainServiceEntity> domainServices,
        List<ApplicationEventEntity> applicationEvents,
        List<AiAgentEntity> aiAgents,
        List<WorkflowEntity> workflows,
        List<RagEntity> rags,
        List<SolutionEntity> solutions,
        List<ApiEntity> apis,
        List<ProxyApiEntity> proxyApis,
        List<McpGatewayEntity> mcpGateways,
        List<EtlFlowEntity> etlFlows,
        List<IdentityProviderEntity> identityProviders,
        List<NotificationEntity> notifications,
        List<DocumentEntity> documents,
        List<ModuleEntity> modules,
        List<TransformationEntity> transformations,
        List<CustomCodeEntity> customCodes,
        List<ButtonGroupEntity> buttonGroups,
        List<WorkflowGatewayEntity> workflowGateways,
        List<NoteEntity> notes,
        List<AreaEntity> areas,
        /** Strategic relations between bounded contexts: one element, one file. */
        List<ContextMapRelationEntity> contextMapRelations,
        /** Systems outside the project's boundary, referenced by it. */
        List<ExternalSystemEntity> externalSystems,
        List<ArchimateRelationEntity> archimateRelations,
        /** ArchiMate elements modux has no concept for (nodes, databases, topics…): documentation only. */
        List<ArchimateElementEntity> archimateElements,
        List<UiEntity> uis,
        List<UrlEntity> urls,
        List<InteractionEntity> interactions,
        /** Code tables: code, description, active, sequence (and scope) in one entry each (X-03). */
        List<CodeTableEntity> codeTables,
        /** Kinds of content the business keeps (files, images, videos) and their rules. */
        List<ContentTypeEntity> contentTypes,
        /** Where contents are kept, by name; each environment says what stands behind. */
        List<ContentStoreEntity> contentStores,
        /** Domains the system lives in, with the DNS records no deploy creates. */
        List<DomainEntity> domains,
        /** Feature switches: settings per level (global, group, unit, user) read by rules and screens (X-06). */
        List<FeatureSwitchEntity> featureSwitches,
        /** Several changes or events joined into one. */
        List<EventAggregationEntity> eventAggregations,
        /** What is asked for, apart from how it is built. */
        List<RequirementEntity> requirements,
        /** Functional analyses: requirements and use cases, gathered. */
        List<FunctionalAnalysisEntity> functionalAnalyses,
        /** High-level designs, told over views. */
        List<HlaEntity> hlas,
        /** Workshops: notes that become elements. */
        List<WorkshopEntity> workshops,
        /** Domain stories: how the work is done, sentence by sentence. */
        List<StoryEntity> stories,
        /** Our systems, seen from outside. */
        List<SystemEntity> systems
        ) {

    /** An empty model — the starting point when the store file does not exist yet. */
    public static AllData empty() {
        var constructor = AllData.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        try {
            return (AllData) constructor.newInstance(new Object[constructor.getParameterCount()]);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not build an empty AllData", e);
        }
    }

    public AllData {
        projects = projects != null ? projects : List.of();
        deployments = deployments != null ? deployments : List.of();
        services = services != null ? services : List.of();
        boundedContexts = boundedContexts != null ? boundedContexts : List.of();
        aggregates = aggregates != null ? aggregates : List.of();
        entities = entities != null ? entities : List.of();
        valueObjects = valueObjects != null ? valueObjects : List.of();
        invariants = invariants != null ? invariants : List.of();
        domainEvents = domainEvents != null ? domainEvents : List.of();
        useCases = useCases != null ? useCases : List.of();
        models = models != null ? models : List.of();
        gateways = gateways != null ? gateways : List.of();
        modelMappings = modelMappings != null ? modelMappings : List.of();
        sagas = sagas != null ? sagas : List.of();
        projections = projections != null ? projections : List.of();
        subscriptions = subscriptions != null ? subscriptions : List.of();
        scheduledTriggers = scheduledTriggers != null ? scheduledTriggers : List.of();
        businessRules = businessRules != null ? businessRules : List.of();
        roles = roles != null ? roles : List.of();
        pages = pages != null ? pages : List.of();
        uiAdapters = uiAdapters != null ? uiAdapters : List.of();
        uiShells = uiShells != null ? uiShells : List.of();
        components = components != null ? components : List.of();
        bddScenarios = bddScenarios != null ? bddScenarios : List.of();
        enums = enums != null ? enums : List.of();
        queryServices = queryServices != null ? queryServices : List.of();
        integrationEvents = integrationEvents != null ? integrationEvents : List.of();
        readModels = readModels != null ? readModels : List.of();
        flows = flows != null ? flows : List.of();
        processes = processes != null ? processes : List.of();
        decisions = decisions != null ? decisions : List.of();
        views = views != null ? views : List.of();
        diagrams = diagrams != null ? diagrams : List.of();
        domainServices = domainServices != null ? domainServices : List.of();
        applicationEvents = applicationEvents != null ? applicationEvents : List.of();
        aiAgents = aiAgents != null ? aiAgents : List.of();
        workflows = workflows != null ? workflows : List.of();
        etlFlows = etlFlows != null ? etlFlows : List.of();
        identityProviders = identityProviders != null ? identityProviders : List.of();
        notifications = notifications != null ? notifications : List.of();
        documents = documents != null ? documents : List.of();
        rags = rags != null ? rags : List.of();
        solutions = solutions != null ? solutions : List.of();
        apis = apis != null ? apis : List.of();
        proxyApis = proxyApis != null ? proxyApis : List.of();
        mcpGateways = mcpGateways != null ? mcpGateways : List.of();
        modules = modules != null ? modules : List.of();
        transformations = transformations != null ? transformations : List.of();
        customCodes = customCodes != null ? customCodes : List.of();
        buttonGroups = buttonGroups != null ? buttonGroups : List.of();
        workflowGateways = workflowGateways != null ? workflowGateways : List.of();
        notes = notes != null ? notes : List.of();
        areas = areas != null ? areas : List.of();
        contextMapRelations = contextMapRelations != null ? contextMapRelations : List.of();
        externalSystems = externalSystems != null ? externalSystems : List.of();
        archimateRelations = archimateRelations != null ? archimateRelations : List.of();
        archimateElements = archimateElements != null ? archimateElements : List.of();
        uis = uis != null ? uis : List.of();
        urls = urls != null ? urls : List.of();
        interactions = interactions != null ? interactions : List.of();
        codeTables = codeTables != null ? codeTables : List.of();
        contentTypes = contentTypes != null ? contentTypes : List.of();
        contentStores = contentStores != null ? contentStores : List.of();
        domains = domains != null ? domains : List.of();
        featureSwitches = featureSwitches != null ? featureSwitches : List.of();
        eventAggregations = eventAggregations != null ? eventAggregations : List.of();
        requirements = requirements != null ? requirements : List.of();
        functionalAnalyses = functionalAnalyses != null ? functionalAnalyses : List.of();
        hlas = hlas != null ? hlas : List.of();
        workshops = workshops != null ? workshops : List.of();
        stories = stories != null ? stories : List.of();
        systems = systems != null ? systems : List.of();
    }
}
