package lum.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Vérifie côté serveur que l'utilisateur appartient à l'espace demandé.
 * Le jeton porte la claim "workspaces" : liste de "uuid:ROLE".
 * Un espace inconnu renvoie 404 pour ne pas révéler son existence.
 */
public class WorkspaceFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Workspace-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        try {
            String header = req.getHeader(HEADER);
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Jwt j && "refresh".equals(j.getClaimAsString("typ"))) {
                res.sendError(HttpStatus.UNAUTHORIZED.value(), "Un jeton de rafraîchissement ne donne pas accès à l'API");
                return;
            }
            if (header != null && auth != null && auth.getPrincipal() instanceof Jwt jwt) {
                UUID ws;
                try {
                    ws = UUID.fromString(header);
                } catch (IllegalArgumentException e) {
                    res.sendError(HttpStatus.BAD_REQUEST.value(), "X-Workspace-Id invalide");
                    return;
                }
                List<String> claims = jwt.getClaimAsStringList("workspaces");
                Role role = null;
                if (claims != null) {
                    for (String c : claims) {
                        String[] p = c.split(":");
                        if (p.length == 2 && p[0].equals(ws.toString())) role = Role.valueOf(p[1]);
                    }
                }
                if (role == null) {
                    res.sendError(HttpStatus.NOT_FOUND.value(), "Espace de travail introuvable");
                    return;
                }
                WorkspaceContext.set(new WorkspaceContext(UUID.fromString(jwt.getSubject()), ws, role));
            }
            chain.doFilter(req, res);
        } finally {
            WorkspaceContext.clear();
        }
    }
}
