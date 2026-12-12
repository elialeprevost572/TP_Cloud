package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.WorkspaceContext;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Moments de l'année d'un tome : noms libres, et ordre chronologique réglé année par année. Sans bookId : bibliothèque globale (sans tome). */
@RestController
@RequestMapping("/api/characters/moments")
public class MomentController {

    record NameIn(String label, UUID bookId) {}
    record MoveIn(UUID afterId, Boolean atStart) {}
    record ResolveIn(UUID bookId, Integer year, String label, String placeAfter, Boolean atStart) {}

    private final MomentService moments;

    public MomentController(MomentService moments) {
        this.moments = moments;
    }

    /** Noms de moments du tome, avec le nombre de dates et d'années où ils servent. */
    @GetMapping
    @Transactional
    public List<Map<String, Object>> list(@RequestParam(required = false) UUID bookId) {
        return moments.list(WorkspaceContext.require().workspaceId(), bookId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public MomentService.Moment create(@RequestBody NameIn b) {
        return moments.createName(WorkspaceContext.requireWrite().workspaceId(), b.bookId(), b.label());
    }

    @PatchMapping("/{id}")
    @Transactional
    public void rename(@PathVariable UUID id, @RequestBody NameIn b) {
        moments.rename(WorkspaceContext.requireWrite().workspaceId(), id, b.label());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean force) {
        moments.delete(WorkspaceContext.requireWrite().workspaceId(), id, force);
    }

    /** Années du tome qui ont au moins un moment utilisé. */
    @GetMapping("/years")
    @Transactional
    public List<Integer> years(@RequestParam(required = false) UUID bookId) {
        return moments.years(WorkspaceContext.require().workspaceId(), bookId);
    }

    /** Moments utilisés dans une année du tome, dans l'ordre chronologique. */
    @GetMapping("/years/{year}")
    @Transactional
    public List<MomentService.Placed> year(@PathVariable int year, @RequestParam(required = false) UUID bookId) {
        UUID w = WorkspaceContext.require().workspaceId();
        moments.years(w, bookId);   // nettoie d'abord les dates devenues inutiles
        return moments.yearRows(w, bookId, year);
    }

    /** Déplace un moment dans son année (juste après `afterId`, ou au début). */
    @PatchMapping("/dates/{dateId}")
    @Transactional
    public MomentService.Placed move(@PathVariable UUID dateId, @RequestBody MoveIn b) {
        return moments.move(WorkspaceContext.requireWrite().workspaceId(), dateId, b.afterId(), Boolean.TRUE.equals(b.atStart()));
    }

    /** Date narrative d'un chapitre : renvoie sa clé de tri (année × 10 000 + place du moment dans cette année, dans le tome du chapitre). */
    @PostMapping("/resolve")
    @Transactional
    public Map<String, Object> resolve(@RequestBody ResolveIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.year() == null) throw lum.common.ApiException.badRequest("L'année est obligatoire");
        var p = moments.resolveForChapter(w, b.bookId(), b.year(), b.label(), b.placeAfter(), Boolean.TRUE.equals(b.atStart()));
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("year", b.year());
        out.put("label", p == null ? null : p.label());
        out.put("sortKey", b.year() * 10000 + (p == null ? 0 : p.ordinal()));
        return out;
    }
}
