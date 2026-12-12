package lum.characters;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Lit la structure du service catalog avec le jeton et l'espace de travail de la requête en cours. */
@Component
public class HttpCatalogStructure implements CatalogStructure {

    private static final Logger LOG = LoggerFactory.getLogger(HttpCatalogStructure.class);

    record BookDto(UUID id, UUID seriesId, List<UUID> universeIds, Integer minKey, Integer maxKey) {}
    record Response(List<BookDto> books) {}

    private final RestClient client;

    public HttpCatalogStructure(@Value("${lum.catalog-url:http://localhost:8081}") String catalogUrl) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(2));
        f.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(catalogUrl).requestFactory(f).build();
    }

    @Override
    public Structure load(UUID workspaceId) {
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (!(attrs instanceof ServletRequestAttributes sra)) return new Structure(Map.of(), false);
            String auth = sra.getRequest().getHeader("Authorization");
            Response r = client.get().uri("/api/catalog/structure")
                    .header("Authorization", auth == null ? "" : auth).header("X-Workspace-Id", workspaceId.toString())
                    .retrieve().body(Response.class);
            Map<UUID, Book> books = new HashMap<>();
            if (r != null && r.books() != null)
                for (BookDto b : r.books()) books.put(b.id(), new Book(b.id(), b.seriesId(), new HashSet<>(b.universeIds() == null ? List.of() : b.universeIds()), b.minKey(), b.maxKey()));
            return new Structure(books, true);
        } catch (RuntimeException e) {
            LOG.warn("Structure du catalog indisponible : {}", e.getMessage());
            return new Structure(Map.of(), false);
        }
    }
}
