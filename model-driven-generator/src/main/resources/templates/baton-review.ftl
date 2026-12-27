package ${project.packageName}.${module.slug}.infra.in.rest;

import ${project.packageName}.${module.slug}.application.out.BatonCommands;
import ${project.packageName}.${module.slug}.application.out.BatonCommands.*;
import java.util.*;
import java.util.function.Consumer;
import java.time.Instant;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.context.request.*;
import static org.springframework.web.util.HtmlUtils.htmlEscape;

@org.springframework.stereotype.Service("${jstr(module.slug)}BatonReview")
@lombok.RequiredArgsConstructor
public class BatonReview {
    private final JdbcTemplate db;
    private final List<ConfirmationAuthority> authorities;
    private final jakarta.validation.Validator validator;
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON =
            new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();

    private record Pending(String hash, String payload, Instant expires) {
        @Override public String toString() { return "Pending[redacted]"; }
    }
    private record Envelope(Requester requester, String body) {
        @Override public String toString() { return "Envelope[redacted]"; }
    }
    private record Preview(Intent intent, String description, Requester requester, String role) {
        String digest() {
            if (role == null) return BatonCommands.hash(List.of(intent,description));
            return BatonCommands.hash(List.of(intent.service(),intent.module(),intent.operation(),intent.apiVersion(),
                    requester,role,intent.target(),intent.payloadHash(),intent.keyHash(),description));
        }
        /** The same request, as the review that already exists would bind it. */
        Preview as(String id) {
            return new Preview(new Intent(intent.service(),intent.module(),intent.operation(),intent.apiVersion(),intent.issuer(),
                    intent.subject(),intent.target(),intent.payloadHash(),BatonCommands.hash(id)),description,requester,role);
        }
        /** Without a key only the pending review of the same request counts; with one, the key is spent for good. */
        String slot(String key) {
            return key==null ? "i:"+as("").digest() : "k:"+BatonCommands.hash(List.of(intent.service(),intent.module(),
                    intent.operation(),intent.issuer(),intent.subject(),intent.target().tenant(),key));
        }
        String actorHash() { return BatonCommands.hash(new Requester(intent.issuer(),intent.subject())); }
        @Override public String toString() { return "Preview[redacted]"; }
    }

    private record Existing(String id, String hash, String decision) {}

    /** A decided or expired review gives back the slot of a request sent without a key. */
    private static final String RELEASE = "request_slot=case when request_slot like 'i:%' then null else request_slot end";

    private static ResponseStatusException denied() { return new ResponseStatusException(HttpStatus.FORBIDDEN); }

    private Preview preview(UUID id, String operation, String version, Object command, String role, Requester original) {
        if (authorities.size()!=1 || !(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken actor)
                || !actor.isAuthenticated() || actor.getToken().getSubject()==null || actor.getToken().getIssuer()==null
                || actor.getToken().getExpiresAt()==null || !actor.getToken().getExpiresAt().isAfter(Instant.now())
                || command==null || !validator.validate(command).isEmpty()) throw denied();
        var current = new Requester(actor.getToken().getClaimAsString("iss"),actor.getToken().getSubject());
        if (current.subject().isBlank() || current.issuer().isBlank()) throw denied();
        if (role != null && original != null && (!current.issuer().equals(original.issuer())
                || current.subject().equals(original.subject())
                || actor.getAuthorities().stream().noneMatch(a -> ("ROLE_"+role).equals(a.getAuthority())))) throw denied();
        var requester = original == null ? current : original;
        var authority = authorities.get(0);
        var target = authority.authorizeAndLock(actor, operation, command);
        if (target==null || java.util.stream.Stream.of(target.tenant(),target.scope(),target.resource(),target.version())
                .anyMatch(value -> value==null || value.isBlank())) throw denied();
        String description = role == null ? authority.selfReview(actor,operation,command,target)
                : authority.independentReview(actor,operation,command,target,requester);
        if (description==null || description.isBlank()) throw denied();
        return new Preview(BatonCommands.intent(actor,operation,version,command,target,id.toString()),description,requester,role);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60000)
    public void expire() {
        db.update("update modux_command_review set payload=null,decision='expired',"+RELEASE+" where decision='pending' and expires_at<=?",
                java.sql.Timestamp.from(Instant.now()));
    }

    /**
     * Opens a review, or answers with the one the same request already has: a retry after a lost
     * answer never leaves two. It is authorized again each time and its expiry does not move.
     */
    @Transactional
    public UUID propose(String operation, String version, String role, Object command) {
        var id = UUID.randomUUID();
        var preview = preview(id,operation,version,command,role,null);
        String payload;
        try {
            payload=JSON.writeValueAsString(command);
            if (role!=null) payload=JSON.writeValueAsString(new Envelope(preview.requester(),payload));
        }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw denied(); }
        if (payload.length()>16384) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        var request=((ServletRequestAttributes)RequestContextHolder.currentRequestAttributes()).getRequest();
        var keys=request.getHeaders("Idempotency-Key");
        String slot=preview.slot(keys!=null && keys.hasMoreElements() ? BatonCommandGuard.header(request,"Idempotency-Key") : null);
        db.update("update modux_command_review set payload=null,decision='expired',"+RELEASE
                +" where request_slot=? and decision='pending' and expires_at<=?",slot,java.sql.Timestamp.from(Instant.now()));
        for (int attempt=0; attempt<2; attempt++) {
            if (db.update("insert into modux_command_review(review_id,intent_hash,payload,requester_hash,approval_role,expires_at,decision,request_slot)"
                    +" values (?,?,?,?,?,?,'pending',?) on conflict do nothing",
                    id.toString(),preview.digest(),payload,preview.actorHash(),role,java.sql.Timestamp.from(Instant.now().plusSeconds(300)),slot)==1) return id;
            var existing=db.query("select review_id,intent_hash,decision from modux_command_review where request_slot=?",
                    (r,i)->new Existing(r.getString("review_id"),r.getString("intent_hash"),r.getString("decision")),slot).stream().findFirst();
            // decided between the two statements: its slot is free again
            if (existing.isEmpty()) continue;
            if (!"pending".equals(existing.get().decision())) throw new ResponseStatusException(HttpStatus.GONE);
            if (!existing.get().hash().equals(preview.as(existing.get().id()).digest())) throw new ResponseStatusException(HttpStatus.CONFLICT);
            return UUID.fromString(existing.get().id());
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @Transactional
    public <C> ResponseEntity<String> review(UUID id, String operation, String version, String role, Class<C> type, String action, Consumer<C> execute) {
        var request=((ServletRequestAttributes)RequestContextHolder.currentRequestAttributes()).getRequest();
        var row=db.query("select * from modux_command_review where review_id=? and decision='pending' for update",
            (r,i)->new Pending(r.getString("intent_hash"),r.getString("payload"),r.getTimestamp("expires_at").toInstant()),
            id.toString()).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE));
        if (!row.expires().isAfter(Instant.now())) throw new ResponseStatusException(HttpStatus.GONE);
        C command;
        Requester requester=null;
        try {
            String body=row.payload();
            if (role!=null) {
                var envelope=JSON.readValue(body,Envelope.class);
                requester=envelope.requester();
                if (requester==null || requester.subject()==null || requester.subject().isBlank()) throw denied();
                body=envelope.body();
            }
            command=JSON.readValue(body,type);
        }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw denied(); }
        var preview=preview(id,operation,version,command,role,requester);
        if (!row.hash().equals(preview.digest())) throw denied();
        var target=preview.intent().target();
        var session=request.getSession(false);
        if (session==null) throw denied();
        String key="review."+id+"."+preview.actorHash();
        if ("view".equals(action)) {
            var csrf=(CsrfToken)request.getAttribute(CsrfToken.class.getName());
            if (csrf==null) throw denied();
            session.setAttribute(key,row.hash());
            return page(role==null?"Review requested change":"Independent approval",
                "<h2>"+htmlEscape(preview.description())+"</h2><dl>"
                +(role==null?"":field("Approver role",role)+field("Requester",BatonCommands.hash(requester).substring(0,12)))
                +field("Action",operation+" · "+version)+field("Tenant",target.tenant())+field("Scope",target.scope())
                +field("Resource",target.resource())+field("Version",target.version())+field("Expires",java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm:ss 'UTC'", Locale.ENGLISH)
                        .withZone(java.time.ZoneOffset.UTC).format(row.expires()))
                +"</dl><p>Approving applies this change immediately.</p>"
                +"<form method='post'><input type='hidden' name='"+htmlEscape(csrf.getParameterName())+"' value='"+htmlEscape(csrf.getToken())+"'>"
                +"<button name='decision' value='reject'>Reject</button>"
                +"<button name='decision' value='approve'>Approve and apply</button></form>");
        }
        if (!row.hash().equals(session.getAttribute(key)) || !"POST".equals(request.getMethod())
                || !Set.of("approve","reject").contains(action)) throw denied();
        session.removeAttribute(key);
        boolean approve="approve".equals(action);
        if (db.update("update modux_command_review set payload=null,reviewer_hash=?,decided_at=current_timestamp,decision=?,"+RELEASE+" where review_id=? and decision='pending' and expires_at>?",
                preview.actorHash(),approve?"approved":"rejected",id.toString(),java.sql.Timestamp.from(Instant.now()))!=1)
            throw new ResponseStatusException(HttpStatus.GONE);
        if (approve) {
            var approval=new Approval(preview.intent(),preview.intent().subject(),row.expires());
            var attribute=BatonCommandGuard.BrowserDecision.class.getName();
            request.setAttribute(attribute,new BatonCommandGuard.BrowserDecision(id.toString(),approval,requester));
            try { execute.accept(command); } finally { request.removeAttribute(attribute); }
        }
        return page(approve?"Change applied":"Request rejected","<p>"+(approve?"The operation completed.":"Nothing was changed.")+"</p>");
    }

    private static String field(String label,String value) {
        return "<dt>"+label+"</dt><dd>"+htmlEscape(value)+"</dd>";
    }
    static ResponseEntity<String> unavailable(HttpStatusCode status) {
        return page(status,"Review unavailable",status.value()==410
                ? "<p>This request has expired or was already decided. Nothing was changed by this visit.</p>"
                : "<p>Access or the requested change could not be verified. Ask for a new proposal.</p>");
    }

    private static ResponseEntity<String> page(String title,String content) {
        return page(HttpStatus.OK,title,content);
    }

    private static ResponseEntity<String> page(HttpStatusCode status,String title,String content) {
        String head="""
            <!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
            *{box-sizing:border-box}body{margin:0;padding:8vh 16px;background:#f3f6fa;color:#192f45;font:16px/1.5 system-ui}
            main{margin:auto;max-width:560px;background:white;padding:clamp(20px,5vw,40px);border:1px solid #d5dfe6;border-radius:20px}
            strong{color:#006f67;font-size:12px;letter-spacing:2px}h1{font-size:26px;margin:12px 0}
            h2{font-size:19px;font-weight:550;padding:16px;background:#e8f6f3;border-radius:10px;white-space:pre-wrap;overflow-wrap:anywhere}
            dl{display:grid;grid-template-columns:1fr 2fr;gap:12px;padding:12px 0}dt,p{color:#52657a}dd{margin:0;text-align:right;overflow-wrap:anywhere}
            form{display:flex;gap:12px;flex-wrap:wrap}button{flex:auto;background:white;color:#192f45;border:1px solid #b8c5ce;padding:13px;border-radius:9px;cursor:pointer;font:inherit;font-weight:600}
            button:last-child{background:#006b62;border-color:#006b62;color:white}button:hover{box-shadow:0 0 0 3px #abd9d5}
            </style>
            """;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(head+"<title>"+title+"</title><main><strong>MODUX · APPROVALS</strong><h1>"+title+"</h1>"+content+"</main></html>");
    }
}
