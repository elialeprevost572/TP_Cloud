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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Moments de l'année : noms libres, et ordre chronologique réglé année par année. */
@RestController
@RequestMapping("/api/characters/moments")
public class MomentController {

    record NameIn(String label) {}
    record MoveIn(UUID afterId, Boolean atStart) {}
    record ResolveIn(Integer year, String label, String placeAfter, Boolean atStart) {}

    private final MomentService moments;

    public MomentController(MomentService moments) {
        this.moments = moments;
    }

    /** Noms de moments, avec le nombre de dates et d'années où ils servent. */
    @GetMapping
    @Transactional
    public List<Map<String, Object>> list() {
        return moments.list(WorkspaceContext.require().workspaceId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public MomentService.Moment create(@RequestBody NameIn b) {
        return moments.createName(WorkspaceContext.requireWrite().workspaceId(), b.label());
    }

    @PatchMapping("/{id}")
    @Transactional
    public List<Map<String, Object>> rename(@PathVariable UUID id, @RequestBody NameIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        moments.rename(w, id, b.label());
        return moments.list(w);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable UUID id) {
        moments.delete(WorkspaceContext.requireWrite().workspaceId(), id);
    }

    /** Années qui ont au moins un moment utilisé. */
    @GetMapping("/years")
    @Transactional
    public List<Integer> years() {
        return moments.years(WorkspaceContext.require().workspaceId());
    }

    /** Moments utilisés dans une année, dans l'ordre chronologique. */
    @GetMapping("/years/{year}")
    @Transactional
    public List<MomentService.Placed> year(@PathVariable int year) {
        UUID w = WorkspaceContext.require().workspaceId();
        moments.years(w);   // nettoie d'abord les dates devenues inutiles
        return moments.yearRows(w, year);
    }

    /** Déplace un moment dans son année (juste après `afterId`, ou au début). */
    @PatchMapping("/dates/{dateId}")
    @Transactional
    public MomentService.Placed move(@PathVariable UUID dateId, @RequestBody MoveIn b) {
        return moments.move(WorkspaceContext.requireWrite().workspaceId(), dateId, b.afterId(), Boolean.TRUE.equals(b.atStart()));
    }

    /** Date narrative d'un chapitre : renvoie sa clé de tri (année × 10 000 + place du moment dans cette année). */
    @PostMapping("/resolve")
    @Transactional
    public Map<String, Object> resolve(@RequestBody ResolveIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        if (b.year() == null) throw lum.common.ApiException.badRequest("L'année est obligatoire");
        var p = moments.resolveForChapter(w, b.year(), b.label(), b.placeAfter(), Boolean.TRUE.equals(b.atStart()));
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("year", b.year());
        out.put("label", p == null ? null : p.label());
        out.put("sortKey", b.year() * 10000 + (p == null ? 0 : p.ordinal()));
        return out;
    }
}
