<#assign slug = service.name?lower_case?replace("[^a-z0-9]","-",'r')>
<#assign port = (service.port!8080)?c>
<#if service.dockerImageRegistry?? && service.dockerImageRegistry?has_content>
<#assign image = service.dockerImageRegistry + "/" + (service.dockerImageName!slug)>
<#else>
<#assign image = (service.dockerImageName!slug)>
</#if>
apiVersion: apps/v1
kind: Deployment
metadata:
  name: ${slug}
  labels:
    app: ${slug}
spec:
  replicas: ${(service.kubernetesReplicas!1)?c}
  selector:
    matchLabels:
      app: ${slug}
  template:
    metadata:
      labels:
        app: ${slug}
    spec:
      # the app never talks to the Kubernetes API
      automountServiceAccountToken: false
      # the image's non-root user (USER 10001 in the generated Dockerfile)
      securityContext:
        runAsNonRoot: true
        runAsUser: 10001
        runAsGroup: 10001
        fsGroup: 10001
        seccompProfile: {type: RuntimeDefault}
      # Created by the modux deploy pipeline from the local docker login when the
      # registry is private; a missing secret is harmless for public images.
      imagePullSecrets:
        - name: modux-regcred
      containers:
        - name: ${slug}
          # a versioned tag (the project's version), never a floating one: what runs is what was built
          image: ${image}:${project.version!'0.0.1-SNAPSHOT'}
          # a locally loaded image (kind load) is used as is; a registry one is pulled when missing
          imagePullPolicy: IfNotPresent
          # read-only image: only /tmp (Tomcat's work files) is writable
          securityContext:
            allowPrivilegeEscalation: false
            readOnlyRootFilesystem: true
            capabilities: {drop: [ALL]}
          volumeMounts:
            - {name: tmp, mountPath: /tmp}
<#assign keyring = service.outboxEncryptionEnabled && (service.database!"")?has_content>
<#if keyring>
            - {name: outbox-keyring, mountPath: /run/modux, readOnly: true}
</#if>
<#assign wire = service.kafkaEncryptionEnabled!false>
<#if wire>
            - {name: wire-keyring, mountPath: /run/modux-wire, readOnly: true}
</#if>
<#assign profiles = []>
<#if !(service.database?? && service.database?has_content)><#assign profiles = profiles + ["local"]></#if>
<#if (profiles?size > 0) || (authSecret!false) || authorization?? || keyring || wire>
          env:
<#if (profiles?size > 0)>
            # local: no database declared, the app runs self-contained (in-memory H2).
            # With an IdP the pods validate its JWTs (public JWKs) — no client
            # credentials needed in the deployment.
            - name: SPRING_PROFILES_ACTIVE
              value: ${profiles?join(",")}
</#if>
<#if authSecret!false>
            # the key that signs the system's login, the same in every service (required):
            # kubectl create secret generic modux-auth --from-literal=secret="$(openssl rand -hex 32)"
            - name: MODUX_AUTH_SECRET
              valueFrom:
                secretKeyRef:
                  name: modux-auth
                  key: secret
</#if>
<#if keyring>
            - {name: MODUX_OUTBOX_KEYRING, value: /run/modux/keyring.json}
</#if>
<#if wire>
            - {name: MODUX_WIRE_KEYRING, value: /run/modux-wire/keyring.json}
</#if>
<#if authorization??>
            # the keys of the gateway, whose tokens are the only ones this service takes
            - name: MODUX_PERMISSIONS_JWKS
              value: ${authorization.externalGateway?then(authorization.jwksUrl, "http://gateway:8088/.well-known/permissions/jwks.json")?json_string?replace("^(.*)$", '"$1"', "r")}
</#if>
</#if>
          ports:
            - containerPort: ${port}
          resources:
            requests:
              cpu: "${service.kubernetesCpuRequest!'250m'}"
              memory: "${service.kubernetesMemoryRequest!'512Mi'}"
            limits:
              cpu: "${service.kubernetesCpuLimit!'1'}"
              memory: "${service.kubernetesMemoryLimit!'1Gi'}"
<#if service.readinessProbe?? && service.readinessProbe?has_content>
          readinessProbe:
            httpGet:
              path: ${service.readinessProbe}
              port: ${port}
</#if>
<#if service.livenessProbe?? && service.livenessProbe?has_content>
          livenessProbe:
            httpGet:
              path: ${service.livenessProbe}
              port: ${port}
</#if>
      volumes:
        - {name: tmp, emptyDir: {}}
<#if keyring>
        # the keys that encrypt its pending events (required):
        # kubectl create secret generic ${slug}-outbox-keyring --from-file=keyring.json=<file>
        - {name: outbox-keyring, secret: {secretName: ${slug}-outbox-keyring, defaultMode: 0440}}
</#if>
<#if wire>
        # the keys of the Kafka values, the same in every service that writes or reads them (required):
        # kubectl create secret generic modux-wire-keyring --from-file=keyring.json=<file>
        - {name: wire-keyring, secret: {secretName: modux-wire-keyring, defaultMode: 0440}}
</#if>
---
apiVersion: v1
kind: Service
metadata:
  name: ${slug}
spec:
  selector:
    app: ${slug}
  ports:
    - port: ${port}
      targetPort: ${port}
<#if (service.kubernetesHpaEnabled)!false>
---
apiVersion: autoscaling/v2
kind: HorizontalPodAutoscaler
metadata:
  name: ${slug}
spec:
  scaleTargetRef:
    apiVersion: apps/v1
    kind: Deployment
    name: ${slug}
  minReplicas: ${(service.kubernetesHpaMinReplicas!1)?c}
  maxReplicas: ${(service.kubernetesHpaMaxReplicas!5)?c}
  metrics:
    - type: Resource
      resource:
        name: cpu
        target:
          type: Utilization
          averageUtilization: ${(service.kubernetesHpaCpuThreshold!70)?c}
</#if>
<#if ingressUrls?? && ingressUrls?has_content>
---
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: ${slug}
spec:
  rules:
<#list ingressUrls as u>
    - host: ${u.host}
      http:
        paths:
          - path: ${u.path}
            pathType: Prefix
            backend:
              service:
                name: ${slug}
                port:
                  number: ${port}
</#list>
</#if>
---
# Network: only pods of this namespace (the gateway, the shell, sibling services) and, for its
# public URLs, the ingress controller reach ${slug}.
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: ${slug}
spec:
  podSelector:
    matchLabels:
      app: ${slug}
  policyTypes: [Ingress]
  ingress:
    - from:
        - podSelector: {}
<#if ingressUrls?? && ingressUrls?has_content>
        - namespaceSelector: {}
</#if>
      ports:
        - port: ${port}
