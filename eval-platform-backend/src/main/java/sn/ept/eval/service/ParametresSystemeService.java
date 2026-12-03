package sn.ept.eval.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import sn.ept.eval.dto.admin.HistoriqueParametresResponse;
import sn.ept.eval.dto.admin.ModificationParametreRequest;
import sn.ept.eval.exception.RessourceNonTrouveeException;
import sn.ept.eval.model.HistoriqueParametre;
import sn.ept.eval.model.ParametreSysteme;
import sn.ept.eval.model.Utilisateur;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.repository.HistoriqueParametreRepository;
import sn.ept.eval.repository.ParametreSystemeRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * V2 — Paramètres modifiables par l'administrateur. Une valeur choisie (table {@code parametres_systeme}) remplace celle
 * du déploiement ou du code ; chaque changement est tracé avec son ancienne valeur, son motif et son auteur.
 *
 * <p>Les valeurs sont relues en base au plus toutes les {@value #DUREE_CACHE_SECONDES} s (cache vidé aussitôt après un
 * changement sur cette instance) : la marge de tolérance est lue à chaque sauvegarde de copie, on n'interroge pas la
 * base à chaque fois. Avec plusieurs instances, un changement fait sur l'une s'applique aux autres dans ce délai.
 */
@Service
public class ParametresSystemeService implements Reglages {

    private static final Logger log = LoggerFactory.getLogger(ParametresSystemeService.class);
    static final long DUREE_CACHE_SECONDES = 30;
    static final int TAILLE_PAGE = 20;

    private final ParametreSystemeRepository parametreRepository;
    private final HistoriqueParametreRepository historiqueRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final Environment environnement;
    private final Clock clock;

    private record Instantane(Map<String, Integer> valeurs, long expireA) {}

    private volatile Instantane cache;
    /** Revue : incrémentée à chaque changement ; une lecture commencée avant n'écrit pas son instantané périmé. */
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();

    public ParametresSystemeService(ParametreSystemeRepository parametreRepository,
                                    HistoriqueParametreRepository historiqueRepository,
                                    UtilisateurRepository utilisateurRepository, Environment environnement, Clock clock) {
        this.parametreRepository = parametreRepository;
        this.historiqueRepository = historiqueRepository;
        this.utilisateurRepository = utilisateurRepository;
        this.environnement = environnement;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ lecture

    /** Valeur appliquée : celle de l'administrateur s'il en a choisi une, sinon celle du déploiement ou du code. */
    @Override
    public int valeur(ParametreModifiable parametre) {
        Integer choisie = valeursChoisies().get(parametre.name());
        // Revue : une valeur enregistrée avant un resserrement des bornes est ramenée dans les bornes actuelles
        return choisie != null ? Math.max(parametre.min(), Math.min(parametre.max(), choisie)) : defaut(parametre);
    }

    /** True si un administrateur a choisi la valeur (source ADMIN). */
    public boolean estChoisie(ParametreModifiable parametre) {
        return valeursChoisies().containsKey(parametre.name());
    }

    /** Valeur hors choix de l'administrateur : propriété de déploiement si elle est définie, sinon code. */
    public int defaut(ParametreModifiable parametre) {
        if (parametre.propriete() == null) return parametre.defautCode();
        return environnement.getProperty(parametre.propriete(), Integer.class, parametre.defautCode());
    }

    /** Source de la valeur par défaut : DEPLOIEMENT si une propriété de déploiement peut la fixer, sinon CODE. */
    public String sourceDefaut(ParametreModifiable parametre) {
        return parametre.propriete() != null ? ConfigurationSystemeService.DEPLOIEMENT : ConfigurationSystemeService.CODE;
    }

    private Map<String, Integer> valeursChoisies() {
        Instantane c = cache;
        long maintenant = System.nanoTime();
        if (c == null || maintenant - c.expireA() > 0) {
            long avant = generation.get();
            Map<String, Integer> valeurs = parametreRepository.findAll().stream()
                    .collect(Collectors.toUnmodifiableMap(ParametreSysteme::getCle, ParametreSysteme::getValeur));
            c = new Instantane(valeurs, maintenant + DUREE_CACHE_SECONDES * 1_000_000_000L);
            // Un changement validé pendant la lecture : valeurs utilisées cette fois, mais pas gardées 30 s
            if (generation.get() == avant) cache = c;
        }
        return c.valeurs();
    }

    // ------------------------------------------------------------------ modification

    @Transactional
    public ParametreModifiable modifier(String cle, ModificationParametreRequest requete, String emailAdmin) {
        ParametreModifiable parametre = parametre(cle);
        if (requete == null || requete.valeur() == null) {
            throw new IllegalArgumentException("La nouvelle valeur est obligatoire.");
        }
        String motif = requete.motif() == null ? "" : requete.motif().trim();
        if (motif.isEmpty()) {
            throw new IllegalArgumentException("Le motif du changement est obligatoire.");
        }
        if (motif.length() > 500) {
            throw new IllegalArgumentException("Le motif ne doit pas dépasser 500 caractères.");
        }
        int valeur = requete.valeur();
        if (valeur < parametre.min() || valeur > parametre.max()) {
            throw new IllegalArgumentException("« " + parametre.libelle() + " » doit être compris entre "
                    + parametre.min() + " et " + parametre.max() + ".");
        }
        Utilisateur admin = utilisateurRepository.findByEmail(emailAdmin)
                .orElseThrow(() -> new RessourceNonTrouveeException("Administrateur introuvable"));

        // Verrou sur la ligne : deux changements simultanés se suivent, chacun voit la valeur laissée par l'autre
        Optional<ParametreSysteme> existant = parametreRepository.findByIdForUpdate(parametre.name());
        int ancienne = existant.map(ParametreSysteme::getValeur).orElseGet(() -> defaut(parametre));
        if (ancienne == valeur) {
            throw new IllegalArgumentException("La valeur est déjà " + parametre.formater(valeur) + ".");
        }
        LocalDateTime maintenant = LocalDateTime.now(clock);
        if (existant.isPresent()) {
            existant.get().modifier(valeur, maintenant, admin);
        } else {
            // Inséré tout de suite : un premier changement simultané du même paramètre échoue ici (409), sans historique
            parametreRepository.saveAndFlush(new ParametreSysteme(parametre.name(), valeur, maintenant, admin));
        }
        historiqueRepository.save(new HistoriqueParametre(parametre.name(), ancienne, valeur, motif, maintenant, admin));
        log.info("[Paramètres] {} : {} -> {} par l'administrateur ID={}", parametre.name(), ancienne, valeur, admin.getId());

        // Cache vidé tout de suite (lecture dans cette transaction) et après la validation (lectures concurrentes)
        generation.incrementAndGet();
        cache = null;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    generation.incrementAndGet();
                    cache = null;
                }
            });
        }
        return parametre;
    }

    @Transactional(readOnly = true)
    public HistoriqueParametresResponse historique(int page) {
        Page<HistoriqueParametre> resultat = historiqueRepository.findAllByOrderByModifieLeDescIdDesc(
                PageRequest.of(Math.max(0, page), TAILLE_PAGE));
        return new HistoriqueParametresResponse(resultat.getContent().stream().map(h -> new HistoriqueParametresResponse.Ligne(
                h.getCle(), libelle(h.getCle()), h.getAncienneValeur(), h.getNouvelleValeur(), h.getMotif(),
                h.getAuteur().getPrenom() + " " + h.getAuteur().getNom(), h.getModifieLe())).toList(),
                resultat.getNumber(), resultat.getTotalPages(), resultat.getTotalElements());
    }

    private static ParametreModifiable parametre(String cle) {
        return Arrays.stream(ParametreModifiable.values()).filter(p -> p.name().equals(cle)).findFirst()
                .orElseThrow(() -> new RessourceNonTrouveeException("Paramètre inconnu ou non modifiable : " + cle));
    }

    private static String libelle(String cle) {
        return Arrays.stream(ParametreModifiable.values()).filter(p -> p.name().equals(cle)).findFirst()
                .map(ParametreModifiable::libelle).orElse(cle);
    }
}
