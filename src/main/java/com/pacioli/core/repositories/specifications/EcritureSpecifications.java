package com.pacioli.core.repositories.specifications;

import com.pacioli.core.DTO.EcritureFilter;
import com.pacioli.core.models.Ecriture;
import com.pacioli.core.models.Exercise;
import com.pacioli.core.models.Line;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class EcritureSpecifications {
    private EcritureSpecifications() {
    }

    public static Specification<Ecriture> matching(Long exerciseId, Long cabinetId, Long dossierId,
                                                  EcritureFilter filter) {
        return (root, query, cb) -> {
            var dossier = root.get("piece").get("dossier");
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(dossier.get("id"), dossierId));
            predicates.add(cb.equal(dossier.get("cabinet").get("id"), cabinetId));

            if (exerciseId != null) {
                var exerciseQuery = query.subquery(Integer.class);
                var exercise = exerciseQuery.from(Exercise.class);
                exerciseQuery.select(cb.literal(1)).where(
                        cb.equal(exercise.get("id"), exerciseId),
                        cb.equal(exercise.get("dossier"), dossier),
                        cb.between(root.get("entryDate"), exercise.get("startDate"), exercise.get("endDate")));
                predicates.add(cb.exists(exerciseQuery));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.startDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("entryDate"), filter.startDate()));
            }
            if (filter.endDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("entryDate"), filter.endDate()));
            }
            if (filter.journal() != null) {
                predicates.add(cb.like(cb.lower(root.get("journal").get("name")), pattern(filter.journal()), '!'));
            }

            // EXISTS prevents duplicate entries/counts when several lines match. All line filters
            // share this one row, so an account on one line cannot match a debit on another.
            if (filter.hasLineFilters()) {
                var lineQuery = query.subquery(Integer.class);
                var line = lineQuery.from(Line.class);
                List<Predicate> linePredicates = new ArrayList<>();
                linePredicates.add(cb.equal(line.get("ecriture"), root));
                if (filter.account() != null) {
                    linePredicates.add(cb.like(cb.lower(line.get("account").get("account")), pattern(filter.account()), '!'));
                }
                if (filter.label() != null) {
                    linePredicates.add(cb.like(cb.lower(line.get("label")), pattern(filter.label()), '!'));
                }
                if (filter.debit() != null) {
                    linePredicates.add(cb.equal(line.get("debit"), filter.debit()));
                }
                if (filter.credit() != null) {
                    linePredicates.add(cb.equal(line.get("credit"), filter.credit()));
                }
                lineQuery.select(cb.literal(1)).where(linePredicates.toArray(Predicate[]::new));
                predicates.add(cb.exists(lineQuery));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String pattern(String text) {
        return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
