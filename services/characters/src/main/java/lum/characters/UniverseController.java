package lum.characters;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lum.common.WorkspaceContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Univers d'un personnage, d'une organisation, d'une arme, d'un pouvoir, d'une technique, d'une spécialité, d'un lieu ou d'une intrigue. */
@RestController
@RequestMapping("/api/characters/universes")
public class UniverseController {

    record SetIn(String entity, UUID entityId, List<UUID> universeIds, String mode) {}

    private final UniverseService universes;

    public UniverseController(UniverseService universes) {
        this.universes = universes;
    }

    /** Univers choisis, déduits et effectifs d'un élément. */
    @GetMapping("/of")
    public UniverseService.Info of(@RequestParam String entity, @RequestParam UUID entityId) {
        return universes.info(WorkspaceContext.require().workspaceId(), entity, entityId);
    }

    /** Univers effectifs de tous les éléments d'un type (identifiant → univers), pour les listes. */
    @GetMapping("/effective")
    public Map<UUID, List<UUID>> effective(@RequestParam String entity) {
        return universes.effective(WorkspaceContext.require().workspaceId(), entity);
    }

    @PutMapping("/of")
    @Transactional
    public UniverseService.Info set(@RequestBody SetIn b) {
        UUID w = WorkspaceContext.requireWrite().workspaceId();
        universes.set(w, b.entity(), b.entityId(), b.universeIds() == null ? List.of() : b.universeIds(), b.mode() == null ? "AUTO" : b.mode());
        return universes.info(w, b.entity(), b.entityId());
    }
}
