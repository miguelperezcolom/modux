<#-- The copies of an environment: included by deploy-k8s.ftl when it says where they go. -->
<#macro copyKeys>
                # where the copies go. Its keys: kubectl create secret generic ${projectSlug}-backup --from-literal=access-key=… --from-literal=secret-key=…
                - {name: RCLONE_CONFIG, value: /dev/null}
                - {name: TO, value: ${yamlString("copies:" + backup.bucket + "/" + backup.folder)}}
                - {name: RCLONE_CONFIG_COPIES_TYPE, value: s3}
                - {name: RCLONE_CONFIG_COPIES_PROVIDER, value: <#if backup.endpoint??>Other<#else>AWS</#if>}
<#if backup.endpoint??>
                - {name: RCLONE_CONFIG_COPIES_ENDPOINT, value: ${yamlString(backup.endpoint)}}
</#if>
                - {name: RCLONE_CONFIG_COPIES_REGION, value: ${yamlString(backup.region)}}
                - {name: RCLONE_CONFIG_COPIES_NO_CHECK_BUCKET, value: "true"}
                - name: RCLONE_CONFIG_COPIES_ACCESS_KEY_ID
                  valueFrom: {secretKeyRef: {name: ${projectSlug}-backup, key: access-key}}
                - name: RCLONE_CONFIG_COPIES_SECRET_ACCESS_KEY
                  valueFrom: {secretKeyRef: {name: ${projectSlug}-backup, key: secret-key}}
</#macro>
<#macro files>
                # the files this environment keeps itself: name=bucket
                - {name: STORES, value: ${yamlString(backup.stores?map(s -> s.name + "=" + s.bucket)?join(" "))}}
<#if backup.stores?has_content>
                - {name: RCLONE_CONFIG_FILES_TYPE, value: s3}
                - {name: RCLONE_CONFIG_FILES_PROVIDER, value: SeaweedFS}
                - {name: RCLONE_CONFIG_FILES_ENDPOINT, value: "http://content-store:8333"}
                - name: RCLONE_CONFIG_FILES_ACCESS_KEY_ID
                  valueFrom: {secretKeyRef: {name: ${projectSlug}-content, key: access-key}}
                - name: RCLONE_CONFIG_FILES_SECRET_ACCESS_KEY
                  valueFrom: {secretKeyRef: {name: ${projectSlug}-content, key: secret-key}}
</#if>
</#macro>
<#macro database>
                - {name: DATABASES, value: ${yamlString(databases?join(" "))}}
                - {name: PGHOST, value: postgres}
                - {name: PGUSER, value: user_app}
                - name: PGPASSWORD
                  valueFrom: {secretKeyRef: {name: ${projectSlug}-db, key: password}}
</#macro>
<#macro mounts>
              resources:
                requests: {cpu: 50m, memory: 128Mi}
                limits: {memory: 1Gi}
              volumeMounts:
                - {name: work, mountPath: /work}
                - {name: scripts, mountPath: /scripts}
</#macro>
<#macro job name schedule suspended>
---
apiVersion: batch/v1
kind: CronJob
metadata:
  name: ${name}
  namespace: ${namespace}
spec:
  schedule: ${yamlString(schedule)}
  timeZone: Etc/UTC
  suspend: ${suspended?c}
  concurrencyPolicy: Forbid
  successfulJobsHistoryLimit: 3
  failedJobsHistoryLimit: 5
  jobTemplate:
    spec:
      backoffLimit: ${suspended?then(0, 2)}
      template:
        metadata:
          labels: {app: ${name}}
        spec:
          restartPolicy: Never
          enableServiceLinks: false
<#nested>
          volumes:
            - {name: work, emptyDir: {}}
            - name: scripts
              configMap: {name: backup-scripts}
</#macro>
---
# the copies of the databases and the files: made by the CronJob «backup», restored somewhere apart by
# «backup-check» to see that they work, and put back by deploy/backup-${environment}.sh
apiVersion: v1
kind: ConfigMap
metadata:
  name: backup-scripts
  namespace: ${namespace}
data:
<#noparse>
  dump.sh: |
    set -eu
    stamp=$(date -u +%Y-%m-%dT%H%M%SZ)
    mkdir -p "/work/$stamp" && cd "/work/$stamp"
    for db in $DATABASES; do
      echo "Copying the database $db"
      pg_dump --format=custom --file="$db.dump" "$db"
    done
    sha256sum ./*.dump > SHA256SUMS
    echo "$stamp" > /work/stamp
  send.sh: |
    set -eu
    stamp=$(cat /work/stamp)
    rclone copy "/work/$stamp" "$TO/db/$stamp" --exclude SHA256SUMS
    # after the databases: every file they name is there. One that has gone since is kept apart
    # for as long as the copies that name it
    for store in $STORES; do
      if rclone lsf "files:${store#*=}" --max-depth 1 > /dev/null 2>&1; then
        echo "Copying the files of ${store%%=*}"
        rclone sync "files:${store#*=}" "$TO/files/${store%%=*}" --backup-dir "$TO/removed/$stamp/${store%%=*}"
      elif rclone lsd files: > /dev/null; then
        echo "${store%%=*} has no files yet"
      else
        echo "The content store does not answer" >&2; exit 1
      fi
    done
    # what makes it a copy that can be used
    rclone copyto "/work/$stamp/SHA256SUMS" "$TO/db/$stamp/SHA256SUMS"
    echo "Copy $stamp is complete"
    oldest=$(date -u -d "@$(( $(date +%s) - KEEP_DAYS * 86400 ))" +%Y-%m-%dT%H%M%SZ)
    for kind in db removed; do
      for old in $(rclone lsf --dirs-only "$TO/$kind" 2>/dev/null); do
        # some stores keep the empty folder of what was removed
        if [ "${old%/}" \< "$oldest" ] && [ -n "$(rclone lsf -R --files-only "$TO/$kind/$old")" ]; then
          echo "Removing $kind/$old, older than $KEEP_DAYS days"
          rclone purge "$TO/$kind/${old%/}"
        fi
      done
    done
  list.sh: |
    set -eu
    for copy in $(rclone lsf --dirs-only "$TO/db" | sort); do
      [ -n "$(rclone lsf --files-only "$TO/db/$copy")" ] || continue
      if rclone lsf "$TO/db/$copy" | grep -qx SHA256SUMS; then
        echo "${copy%/}  $(rclone size "$TO/db/$copy" | tail -1)"
      else
        echo "${copy%/}  not complete, cannot be used"
      fi
    done
  fetch.sh: |
    set -eu
    copy=${COPY:-}
    if [ -z "$copy" ]; then
      for one in $(rclone lsf --dirs-only "$TO/db" | sort -r); do
        if rclone lsf "$TO/db/$one" | grep -qx SHA256SUMS; then copy=${one%/}; break; fi
      done
      [ -n "$copy" ] || { echo "There is no copy" >&2; exit 1; }
      oldest=$(date -u -d "@$(( $(date +%s) - MAX_AGE_HOURS * 3600 ))" +%Y-%m-%dT%H%M%SZ)
      if [ "$copy" \< "$oldest" ]; then echo "The last copy is from $copy: they have stopped being made" >&2; exit 1; fi
    fi
    echo "Bringing the copy $copy"
    rclone copy "$TO/db/$copy" /work/copy
    [ -s /work/copy/SHA256SUMS ] || { echo "There is no complete copy $copy" >&2; exit 1; }
    cd /work/copy && sha256sum -c SHA256SUMS
  check.sh: |
    set -eu
    # a Postgres of its own, in this pod: the system's is not touched
    initdb --pgdata=/tmp/data --username=user_app --auth=trust > /dev/null
    pg_ctl --pgdata=/tmp/data --options="-k /tmp -h ''" --wait start > /dev/null
    export PGHOST=/tmp PGUSER=user_app
    for file in /work/copy/*.dump; do
      db=$(basename "$file" .dump)
      createdb "$db"
      pg_restore --exit-on-error --dbname="$db" "$file"
      echo "$db: restored, $(psql -d "$db" -tAc "select count(*) from pg_stat_user_tables") tables"
    done
    echo "The copy works"
  files-back.sh: |
    set -eu
    # what is there stays; what the copy had and is missing comes back, the oldest version first
    for store in $STORES; do
      name=${store%%=*}; bucket=${store#*=}
      rclone mkdir "files:$bucket"
      for when in $(rclone lsf --dirs-only "$TO/removed" 2>/dev/null | sort); do
        if [ "${when%/}" \< "$COPY" ]; then continue; fi
        if rclone lsf "$TO/removed/$when$name" > /dev/null 2>&1; then
          rclone copy "$TO/removed/$when$name" "files:$bucket" --ignore-existing
        fi
      done
      if rclone lsf "$TO/files/$name" > /dev/null 2>&1; then
        rclone copy "$TO/files/$name" "files:$bucket" --ignore-existing
      fi
      echo "The files of $name are back"
    done
  restore.sh: |
    set -eu
    # everything is restored apart first: if something fails, the system's data is as it was
    for file in /work/copy/*.dump; do
      db=$(basename "$file" .dump)
      echo "Restoring $db"
      dropdb --if-exists "${db}_restoring"
      createdb "${db}_restoring"
      pg_restore --exit-on-error --dbname="${db}_restoring" "$file"
    done
    sh /scripts/swap.sh _restoring "_before_$MOMENT" $(cd /work/copy && ls ./*.dump | sed 's|^\./||; s|\.dump$||')
    echo "The data of $COPY is back. What there was is in <database>_before_$MOMENT"
  undo.sh: |
    set -eu
    for db in $DATABASES; do
      psql -d postgres -tAc "select 1 from pg_database where datname = '${db}_before_$MOMENT'" | grep -qx 1 \
        || { echo "There is no ${db}_before_$MOMENT" >&2; exit 1; }
    done
    sh /scripts/swap.sh "_before_$MOMENT" "_undone_$MOMENT" $DATABASES
    echo "The data is as it was before restoring"
  swap.sh: |
    set -eu
    # what each database is now goes to <database>$2, and <database>$1 takes its place: all of them or none
    new=$1; kept=$2; shift 2
    {
      echo 'begin;'
      for db in "$@"; do
        echo "select pg_terminate_backend(pid) from pg_stat_activity where datname in ('$db', '$db$new') and pid <> pg_backend_pid();"
        if psql -d postgres -tAc "select 1 from pg_database where datname = '$db'" | grep -qx 1; then
          echo "alter database \"$db\" rename to \"$db$kept\";"
        fi
        echo "alter database \"$db$new\" rename to \"$db\";"
      done
      echo 'commit;'
    } > /tmp/swap.sql
    psql -d postgres -v ON_ERROR_STOP=1 -q -f /tmp/swap.sql > /dev/null
</#noparse>
<@job name="backup" schedule=backup.schedule suspended=false>
          initContainers:
            - name: databases
              image: postgres:16-alpine
              command: ["sh", "/scripts/dump.sh"]
              env:
<@database/>
<@mounts/>
          containers:
            - name: send
              image: rclone/rclone:1.71
              command: ["sh", "/scripts/send.sh"]
              env:
                - {name: KEEP_DAYS, value: "${backup.keepDays?c}"}
<@copyKeys/>
<@files/>
<@mounts/>
</@job>
<@job name="backup-check" schedule=backup.checkSchedule suspended=false>
          securityContext: {runAsUser: 70, runAsGroup: 70, fsGroup: 70, runAsNonRoot: true}
          initContainers:
            - name: bring
              image: rclone/rclone:1.71
              command: ["sh", "/scripts/fetch.sh"]
              env:
                - {name: MAX_AGE_HOURS, value: "${backup.maxAgeHours?c}"}
<@copyKeys/>
<@mounts/>
          containers:
            - name: check
              image: postgres:16-alpine
              command: ["sh", "/scripts/check.sh"]
<@mounts/>
</@job>
# these three never run on their own: deploy/backup-${environment}.sh starts them
<@job name="backup-list" schedule="0 0 1 1 *" suspended=true>
          containers:
            - name: list
              image: rclone/rclone:1.71
              command: ["sh", "/scripts/list.sh"]
              env:
<@copyKeys/>
<@mounts/>
</@job>
<@job name="backup-restore" schedule="0 0 1 1 *" suspended=true>
          initContainers:
            - name: bring
              image: rclone/rclone:1.71
              command: ["sh", "/scripts/fetch.sh"]
              env:
                - {name: COPY, value: "__COPY__"}
<@copyKeys/>
<@mounts/>
            - name: files
              image: rclone/rclone:1.71
              command: ["sh", "/scripts/files-back.sh"]
              env:
                - {name: COPY, value: "__COPY__"}
<@copyKeys/>
<@files/>
<@mounts/>
          containers:
            - name: databases
              image: postgres:16-alpine
              command: ["sh", "/scripts/restore.sh"]
              env:
                - {name: COPY, value: "__COPY__"}
                - {name: MOMENT, value: "__MOMENT__"}
<@database/>
<@mounts/>
</@job>
<@job name="backup-undo" schedule="0 0 1 1 *" suspended=true>
          containers:
            - name: undo
              image: postgres:16-alpine
              command: ["sh", "/scripts/undo.sh"]
              env:
                - {name: MOMENT, value: "__MOMENT__"}
<@database/>
<@mounts/>
</@job>
