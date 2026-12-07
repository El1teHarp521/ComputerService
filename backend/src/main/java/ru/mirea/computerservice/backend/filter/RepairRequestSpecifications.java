package ru.mirea.computerservice.backend.filter;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import ru.mirea.computerservice.backend.domain.RepairRequest;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class RepairRequestSpecifications {
    private RepairRequestSpecifications() {}

    public static Specification<RepairRequest> from(RepairRequestFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.equal(root.get("archived"), filter.archived()));
            if (filter.externalId() != null)
                conditions.add(cb.equal(root.get("externalId"), filter.externalId().toUpperCase(Locale.ROOT)));
            if (filter.clientId() != null)
                conditions.add(cb.equal(root.get("client").get("id"), filter.clientId()));
            if (filter.status() != null) conditions.add(cb.equal(root.get("status"), filter.status()));
            if (filter.priority() != null) conditions.add(cb.equal(root.get("priority"), filter.priority()));
            if (filter.deviceType() != null)
                conditions.add(cb.equal(cb.lower(root.get("deviceType")), filter.deviceType().toLowerCase(Locale.ROOT)));
            if (filter.warrantyRepair() != null)
                conditions.add(cb.equal(root.get("warrantyRepair"), filter.warrantyRepair()));
            if (filter.riskLevel() != null) conditions.add(cb.equal(root.get("riskLevel"), filter.riskLevel()));
            if (filter.tag() != null) {
                var matchingTag = query.subquery(Integer.class);
                var tag = matchingTag.correlate(root).<RepairRequest, String>joinSet("tags");
                matchingTag.select(cb.literal(1))
                        .where(cb.equal(cb.lower(tag), filter.tag().toLowerCase(Locale.ROOT)));
                conditions.add(cb.exists(matchingTag));
            }
            if (filter.minCost() != null) conditions.add(cb.ge(root.get("cost"), filter.minCost()));
            if (filter.maxCost() != null) conditions.add(cb.le(root.get("cost"), filter.maxCost()));
            if (filter.createdFrom() != null)
                conditions.add(cb.greaterThanOrEqualTo(root.get("createdAt"),
                        filter.createdFrom().atStartOfDay().toInstant(ZoneOffset.UTC)));
            if (filter.createdTo() != null)
                conditions.add(cb.lessThan(root.get("createdAt"),
                        filter.createdTo().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)));
            if (!filter.terms().isEmpty()) {
                var client = root.join("client");
                for (String term : filter.terms()) {
                    String like = SearchPatterns.contains(term);
                    conditions.add(cb.or(
                            cb.like(cb.lower(root.get("externalId")), like, '\\'),
                            cb.like(cb.lower(root.get("deviceType")), like, '\\'),
                            cb.like(cb.lower(root.get("problemDescription")), like, '\\'),
                            cb.like(cb.lower(client.get("fullName")), like, '\\')));
                }
            }
            return cb.and(conditions.toArray(Predicate[]::new));
        };
    }
}
