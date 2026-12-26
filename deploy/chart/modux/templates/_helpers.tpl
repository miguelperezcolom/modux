{{- define "modux.fullname" -}}
{{- printf "%s" .Release.Name | trunc 63 | trimSuffix "-" -}}
{{- end -}}

{{- define "modux.jdbcUrl" -}}
{{- if .Values.postgresql.enabled -}}
jdbc:postgresql://{{ .Release.Name }}-postgresql:5432/{{ .Values.postgresql.auth.database }}
{{- else -}}
{{ required "postgresql.enabled=false exige externalDatabase.jdbcUrl" .Values.externalDatabase.jdbcUrl }}
{{- end -}}
{{- end -}}

{{- define "modux.dbUser" -}}
{{- if .Values.postgresql.enabled }}{{ .Values.postgresql.auth.username }}{{ else }}{{ .Values.externalDatabase.username }}{{ end -}}
{{- end -}}

{{/*
Un secreto que se genera una vez y se conserva: el valor dado, el que ya guarda el Secret
del clúster (upgrade) o uno aleatorio (install). Args: (list $ secretName key given).
*/}}
{{- define "modux.stableSecret" -}}
{{- $root := index . 0 -}}
{{- $name := index . 1 -}}
{{- $key := index . 2 -}}
{{- $given := index . 3 -}}
{{- if $given -}}
{{- $given -}}
{{- else -}}
{{- $existing := lookup "v1" "Secret" $root.Release.Namespace $name -}}
{{- $current := "" -}}
{{- if and $existing $existing.data -}}
{{- $current = index $existing.data $key | default "" | b64dec -}}
{{- end -}}
{{- $current | default (randAlphaNum 40) -}}
{{- end -}}
{{- end -}}

{{- define "modux.dbPassword" -}}
{{- if .Values.postgresql.enabled -}}
{{- include "modux.stableSecret" (list . (printf "%s-db" (include "modux.fullname" .)) "MODUX_DB_PASSWORD" .Values.postgresql.auth.password) -}}
{{- else -}}
{{- .Values.externalDatabase.password -}}
{{- end -}}
{{- end -}}

{{- define "modux.editorSecretName" -}}
{{- .Values.editor.existingSecret | default (printf "%s-editor" (include "modux.fullname" .)) -}}
{{- end -}}

{{/*
"true" when an existing release still runs on the database password the chart used to ship
("modux"). It is kept so the database keeps accepting modux: a fresh install always gets a random
one. See the upgrade notes for rotating it.
*/}}
{{- define "modux.dbPasswordIsLegacyDefault" -}}
{{- if and .Values.postgresql.enabled (not .Values.postgresql.auth.password) -}}
{{- $existing := lookup "v1" "Secret" .Release.Namespace (printf "%s-db" (include "modux.fullname" .)) -}}
{{- if and $existing $existing.data (eq (index $existing.data "MODUX_DB_PASSWORD" | default "" | b64dec) "modux") -}}true{{- end -}}
{{- end -}}
{{- end -}}
