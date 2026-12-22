package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DnsRecordType;

/** A record a domain needs and no deploy creates: mail, verifications, a host of somebody else. */
public record DnsRecordEntity(
        /** Within the domain ({@code _dmarc}, {@code mail}); {@code @} or none = the domain itself. */
        String name,
        DnsRecordType type,
        /** As a zone file writes it, without quotes: an MX is {@code 10 mail.acme.com}. */
        String value,
        /** What it is there for: «mail», «Search Console». */
        String purpose
) {
}
