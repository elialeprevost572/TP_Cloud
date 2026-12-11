package lum.characters;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import lum.common.WorkspaceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Après chaque suppression ou modification réussie, retire les événements et dates que plus rien n'utilise, pour que les listes
 * (moments, événements) reflètent exactement ce qui reste saisi.
 */
@Configuration
public class OrphanCleanup implements WebMvcConfigurer {

    private static final Logger LOG = LoggerFactory.getLogger(OrphanCleanup.class);
    private static final Set<String> METHODS = Set.of("DELETE", "PATCH", "PUT");

    private final OrphanService orphans;
    private final TransactionTemplate tx;

    public OrphanCleanup(OrphanService orphans, TransactionTemplate tx) {
        this.orphans = orphans;
        this.tx = tx;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public void afterCompletion(HttpServletRequest req, HttpServletResponse res, Object handler, Exception ex) {
                if (ex != null || res.getStatus() >= 300 || !METHODS.contains(req.getMethod())) return;
                try {
                    var w = WorkspaceContext.require().workspaceId();
                    tx.executeWithoutResult((s) -> orphans.purge(w));
                } catch (RuntimeException e) {
                    LOG.warn("Nettoyage des événements inutilisés impossible : {}", e.getMessage());
                }
            }
        }).addPathPatterns("/api/characters/**");
    }
}
