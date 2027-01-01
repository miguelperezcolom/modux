package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.AnonymizationStrategy;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.PiiClassification;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldStereotype;

import java.util.List;

public record ModelFieldEntity(
        String id,
        String name,
        boolean basicType,
        FieldDataType type,
        String modelId,
        /** {@code isEnum}: what the editor wrote up to 0.6.8. */
        @JsonProperty("enum") @com.fasterxml.jackson.annotation.JsonAlias("isEnum") boolean isEnum,
        String enumId,
        List<ModelFieldValidationEntity> validations,
        /** Privacy classification; null/NONE when the field carries no personal data. */
        PiiClassification piiClassification,
        /** How the field is anonymized on erasure requests; meaningful when piiClassification != NONE. */
        AnonymizationStrategy anonymizationStrategy,
        /** Optional human label for UIs; falls back to the humanized field name. */
        String label,
        /** Column priority for compact listings (1 = most important); null = no preference. */
        Integer priority,
        /** Marks the field as the row title in compact/master-detail listings. */
        Boolean identifier,
        /**
         * When set, the field is typed by a VALUE OBJECT (a domain type WITH invariants), as
         * opposed to {@code modelId} (a pure Model), {@code enumId} (an enum) or a basic type.
         */
        String valueObjectId,
        /** When set, the field is typed by a child ENTITY (has identity), by its id. */
        String entityId,
        /**
         * Multiplicity: true = a COLLECTION of the type (List/Set), false/null = a single value. With
         * {@code entityId} it is a child collection: rows of a child table with a foreign key to the
         * aggregate, queryable by any column, edited as an inline grid.
         */
        Boolean collection,
        /**
         * How it is shown, in Mateu's words (richText, html, markdown, textarea…): a text with
         * formatting is edited with an editor and shown rendered, and stored without a length limit.
         */
        FieldStereotype stereotype,
        /**
         * Kept by the system, not typed by a person (a state, a number assigned on publishing, who
         * asked for it): shown read-only in forms, and a generic edit keeps its stored value.
         */
        Boolean readOnly,
        /**
         * A value the system supplies instead of the caller: CURRENT_USER (who runs the use case), CURRENT_USER_NAME (their name, to show it),
         * NOW (date and time of the clock), TODAY or BUSINESS_DATE (the date the business is on in the
         * caller's scope: rolled by the night audit, not the server's clock), BUSINESS_NOW (that date
         * with the time of day in the scope's zone) or SEQUENCE (the next correlative number of that field). An operation's input field with one is filled by the use case
         * that calls it — «requested by», «approved at» — never typed nor taken from the command. In the
         * model of a row of a captured table, CHANGE_KIND (CREATED, UPDATED, DELETED, EXISTING) and
         * CHANGED_AT (when) say of the change what its columns do not.
         */
        String systemValue,
        /**
         * The aggregate this field references (X-11), whatever its name: {@code companyProfileId},
         * {@code chargedRoomTypeId} or a self reference such as {@code baseRateId}. The form picks one
         * of them from a searchable list and the listing shows its label. Without it, only a field
         * named {@code {aggregate}Id} is taken as a reference.
         */
        String referenceAggregateId,
        /**
         * For a {@code money} field (X-07): the field holding its currency code. A field of the model
         * with that name is shared (several amounts in one currency); otherwise the generator adds it
         * as a three-letter text next to the amount. Without it, the amount is in the default currency.
         */
        String currencyField,
        /** The content type a file field holds: the field keeps its reference (see {@link ContentTypeEntity}). */
        String contentTypeId,
        /**
         * Shown only while this condition holds (X-06), written with feature switches:
         * {@code feature('deposits')}, {@code feature('checkInMode') == 'KIOSK'}. Evaluated for the
         * caller when the form is built.
         */
        String visibleWhen,
        /**
         * Required only while this condition holds (X-06), as {@code visibleWhen}: the form marks it
         * required and the domain refuses an empty value (400).
         */
        String requiredWhen,
        /**
         * What it is worth, from other fields of the same model: {@code arrival + nights},
         * {@code price * units}. Kept in the row and worked out again on every change; nobody types it.
         */
        String computed,
        /** For a field of an aggregate with systemValue SEQUENCE: how its number is written, and what has a series of its own. */
        NumberingEntity numbering,
        /** Opt into a remote reference on a portable root. The local observation expires after this many seconds. */
        Integer referenceMaxAgeSeconds
) {

    /** Backward-compatible constructor for local references. */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype, Boolean readOnly,
                            String systemValue, String referenceAggregateId, String currencyField, String contentTypeId,
                            String visibleWhen, String requiredWhen, String computed, NumberingEntity numbering) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype,
                readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen,
                computed, numbering, null);
    }

    public ModelFieldEntity withReferenceMaxAgeSeconds(Integer seconds) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField,
                contentTypeId, visibleWhen, requiredWhen, computed, numbering, seconds);
    }

    /** Whether the system gives it a number. */
    public boolean numbered() {
        return "SEQUENCE".equals(systemValue);
    }

    /** The same field numbered that way. */
    public ModelFieldEntity withNumbering(NumberingEntity numbering) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Whether nobody types it: it is worked out from other fields. */
    
    public boolean workedOut() {
        return computed != null && !computed.isBlank();
    }

    /** The same field worked out that way. */
    public ModelFieldEntity withComputed(String computed) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** The same field with everything of {@code other} that the older constructors do not take. */
    public ModelFieldEntity carrying(ModelFieldEntity other) {
        return withReferenceAggregateId(other.referenceAggregateId()).withCurrencyField(other.currencyField()).withContentTypeId(other.contentTypeId())
                .withConditions(other.visibleWhen(), other.requiredWhen()).withComputed(other.computed()).withNumbering(other.numbering())
                .withReferenceMaxAgeSeconds(other.referenceMaxAgeSeconds());
    }

    /** Backward-compatible constructor (pre-contentTypeId and pre-X-06 callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype, Boolean readOnly,
                            String systemValue, String referenceAggregateId, String currencyField) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype,
                readOnly, systemValue, referenceAggregateId, currencyField, null, null, null, null, null);
    }

    /** The same field holding that content type (what a save that does not model it carries over). */
    public ModelFieldEntity withContentTypeId(String contentTypeId) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** The same field kept as the JSON text of what it has inside. */
    public ModelFieldEntity asJsonText() {
        return new ModelFieldEntity(id, name, true, FieldDataType.array, null, false, null, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, null,
                null, null, stereotype, readOnly, systemValue, null, currencyField, null, visibleWhen, requiredWhen, computed, numbering, null);
    }

    /** Whether it holds a content: a file kept in a content store. */
    public boolean holdsContent() {
        return contentTypeId != null && !contentTypeId.isBlank()
                && type == FieldDataType.file;
    }

    /** The same field with its feature conditions (what a save that does not model them carries over). */
    public ModelFieldEntity withConditions(String visibleWhen, String requiredWhen) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Backward-compatible constructor (pre-currencyField callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype, Boolean readOnly,
                            String systemValue, String referenceAggregateId) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype,
                readOnly, systemValue, referenceAggregateId, null, null, null, null, null, null);
    }

    /** The same field with its amount's currency in that field (what a save that does not model it carries over). */
    public ModelFieldEntity withCurrencyField(String currencyField) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Backward-compatible constructor (pre-referenceAggregateId callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype, Boolean readOnly,
                            String systemValue) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype,
                readOnly, systemValue, null);
    }

    /** The same field referencing that aggregate (what a save that does not model it carries over). */
    public ModelFieldEntity withReferenceAggregateId(String referenceAggregateId) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** The values a field can take from the system. */
    public static final java.util.Set<String> SYSTEM_VALUES = java.util.Set.of("CURRENT_USER", "CURRENT_USER_NAME", "NOW", "TODAY", "SEQUENCE",
            "BUSINESS_DATE", "BUSINESS_NOW", "CHANGE_KIND", "CHANGED_AT");

    /** Backward-compatible constructor (pre-systemValue callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype, Boolean readOnly) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype,
                readOnly, null);
    }

    /** The same field with that system value (what a save that does not model it carries over). */
    public ModelFieldEntity withSystemValue(String systemValue) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Backward-compatible constructor (pre-readOnly callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection, FieldStereotype stereotype) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, stereotype, null);
    }

    /** The same field, read-only or not (what a save that does not model it carries over). */
    public ModelFieldEntity withReadOnly(Boolean readOnly) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Backward-compatible constructor (pre-stereotype callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId,
                            String entityId, Boolean collection) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, entityId, collection, null);
    }

    /** The same field with that stereotype (what a save that does not model it carries over). */
    public ModelFieldEntity withStereotype(FieldStereotype stereotype) {
        return new ModelFieldEntity(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, label, priority, identifier, valueObjectId,
                entityId, collection, stereotype, readOnly, systemValue, referenceAggregateId, currencyField, contentTypeId, visibleWhen, requiredWhen, computed, numbering, referenceMaxAgeSeconds);
    }

    /** Whether it holds a long text (formatted or not): stored as text, never varchar(255). */
    public boolean longText() {
        return stereotype != null && java.util.Set.of(FieldStereotype.richText, FieldStereotype.html,
                FieldStereotype.markdown, FieldStereotype.textarea).contains(stereotype);
    }

    /** Backward-compatible constructor (pre-entity/collection callers). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier, String valueObjectId) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, valueObjectId, null, null);
    }

    /** Backward-compatible constructor (pre-valueObject callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification, AnonymizationStrategy anonymizationStrategy,
                            String label, Integer priority, Boolean identifier) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, piiClassification,
                anonymizationStrategy, label, priority, identifier, null, null, null);
    }

    /** Backward-compatible constructor (pre-PII callers and stores). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations, null, null,
                null, null, null, null);
    }

    /** Backward-compatible constructor (pre-label/priority callers). */
    public ModelFieldEntity(String id, String name, boolean basicType, FieldDataType type,
                            String modelId, boolean isEnum, String enumId,
                            List<ModelFieldValidationEntity> validations,
                            PiiClassification piiClassification,
                            AnonymizationStrategy anonymizationStrategy) {
        this(id, name, basicType, type, modelId, isEnum, enumId, validations,
                piiClassification, anonymizationStrategy, null, null, null);
    }
}
