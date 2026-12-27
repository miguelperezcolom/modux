package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.TenancyStrategy;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScopeEntity;

import java.util.Collection;
import java.util.List;

/** The scopes of the projects, read as the generator reads them: {@code SHARED_SCHEMA} alone means a {@code tenantId}. */
final class ProjectScopes {

    private ProjectScopes() {
    }

    static List<ScopeEntity> of(Collection<Object> elements) {
        return elements.stream().filter(ProjectEntity.class::isInstance).map(ProjectEntity.class::cast)
                .map(p -> of(p, elements)).filter(java.util.Objects::nonNull).toList();
    }

    private static ScopeEntity of(ProjectEntity project, Collection<Object> elements) {
        if (project.scope() != null) return project.scope();
        var strategy = project.tenancyStrategy() != null ? project.tenancyStrategy()
                : elements.stream().filter(DeploymentEntity.class::isInstance).map(DeploymentEntity.class::cast)
                        .filter(d -> DeploymentEntity.idFor(project.id()).equals(d.id()))
                        .map(DeploymentEntity::tenancyStrategy).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        return strategy == TenancyStrategy.SHARED_SCHEMA ? ScopeEntity.builder().build() : null;
    }
}
