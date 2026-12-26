package ${project.packageName}.${module.slug}.infra.in.rest;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
<#if translations>
import org.springframework.web.bind.annotation.RequestHeader;
</#if>
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The lists of values of ${javaComment(module.name)}'s code tables: GET /lov/{table} answers its active codes in
 * their sequence<#if codeTables?filter(t -> t.scoped)?has_content> (a scoped table needs ?scopeId=…)</#if>.<#if translations>
 * A translatable table answers each description in the caller's language: {@code ?locale=fr}, else
 * the {@code Accept-Language} header, else the code's own description. A translation for the
 * language alone ({@code fr}) serves its regions ({@code fr-CA}) too.</#if>
 */
@RestController
@RequestMapping("/lov")
@RequiredArgsConstructor
public class ${lovClassName} {

    /** One code of a list of values. */
    public record LovItem(String code, String description) {}

<#macro describe t><#if t.translatable>translated(e.getDescription(), e.getTranslations(), languages,
                            ${project.packageName}.${module.slug}.infra.out.persistence.${t.name}TranslationEntity::getLocale,
                            ${project.packageName}.${module.slug}.infra.out.persistence.${t.name}TranslationEntity::getDescription)<#else>e.getDescription()</#if></#macro>
<#list codeTables as t>
    final ${project.packageName}.${module.slug}.infra.out.persistence.${t.name}EntityRepository ${t.name?uncap_first}Rows;
</#list>

    @GetMapping("/{table}")<#if translations>
    @org.springframework.transaction.annotation.Transactional(readOnly = true)</#if>
    public ResponseEntity<List<LovItem>> lov(@PathVariable String table,
                                             @RequestParam(required = false) String scopeId<#if translations>,
                                             @RequestParam(required = false) String locale,
                                             @RequestHeader(value = "Accept-Language", required = false) String acceptLanguage</#if>) {<#if translations>
        var languages = languages(locale != null && !locale.isBlank() ? locale : acceptLanguage);</#if>
        return switch (table.toLowerCase(java.util.Locale.ROOT)) {
<#list codeTables as t>
            case "${jstr(t.slug)}" -> <#if t.scoped>scopeId == null || scopeId.isBlank()
                    ? ResponseEntity.badRequest().build()
                    : ResponseEntity.ok(${t.name?uncap_first}Rows.findLov(scopeId).stream()
                            .map(e -> new LovItem(e.getCode(), <@describe t/>)).toList());<#else>ResponseEntity.ok(${t.name?uncap_first}Rows.findLov().stream()
                    .map(e -> new LovItem(e.getCode(), <@describe t/>)).toList());</#if>
</#list>
            default -> ResponseEntity.notFound().build();
        };
    }
<#if translations>

    /** The languages asked for, most wanted first ({@code fr-CA,fr;q=0.8,en;q=0.5}). */
    static List<String> languages(String asked) {
        if (asked == null || asked.isBlank()) return List.of();
        try {
            return java.util.Locale.LanguageRange.parse(asked).stream()
                    .map(r -> r.getRange().toLowerCase(java.util.Locale.ROOT))
                    .filter(r -> !r.equals("*"))
                    .toList();
        } catch (IllegalArgumentException unreadable) {
            return List.of(asked.trim().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** The description in the first language asked for that has one (exact, then the language alone), else the code's own. */
    static <T> String translated(String own, java.util.Collection<T> translations, List<String> languages,
                                 java.util.function.Function<T, String> localeOf, java.util.function.Function<T, String> textOf) {
        if (translations == null || translations.isEmpty() || languages.isEmpty()) return own;
        for (var language : languages) {
            for (var exact : new boolean[] {true, false}) {
                for (var t : translations) {
                    var tag = localeOf.apply(t);
                    if (tag == null || textOf.apply(t) == null || textOf.apply(t).isBlank()) continue;
                    tag = tag.trim().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
                    var wanted = exact ? language : language.split("-")[0];
                    if (tag.equals(wanted)) return textOf.apply(t);
                }
            }
        }
        return own;
    }
</#if>
}
