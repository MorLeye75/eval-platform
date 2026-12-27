package sn.ept.eval.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import sn.ept.eval.dto.auth.LoginRequest;
import sn.ept.eval.dto.auth.LoginResponse;
import sn.ept.eval.model.Utilisateur;
import sn.ept.eval.repository.UtilisateurRepository;
import sn.ept.eval.security.CookieJeton;
import sn.ept.eval.security.jwt.JwtUtils;
import sn.ept.eval.security.services.TentativesConnexionService;
import sn.ept.eval.security.services.UserDetailsImpl;

import java.time.Clock;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/auth")
@Tag(name = "Authentification", description = "Endpoints d'authentification JWT et profil utilisateur")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final UtilisateurRepository utilisateurRepository;
    private final JwtUtils jwtUtils;
    private final Clock clock;
    private final TentativesConnexionService tentativesConnexionService;
    private final CookieJeton cookieJeton;

    public AuthController(AuthenticationManager authenticationManager, UtilisateurRepository utilisateurRepository,
                          JwtUtils jwtUtils, Clock clock, TentativesConnexionService tentativesConnexionService,
                          CookieJeton cookieJeton) {
        this.authenticationManager = authenticationManager;
        this.utilisateurRepository = utilisateurRepository;
        this.jwtUtils = jwtUtils;
        this.clock = clock;
        this.tentativesConnexionService = tentativesConnexionService;
        this.cookieJeton = cookieJeton;
    }

    @Operation(
            summary = "Authentification de l'utilisateur (Login)",
            description = "Valide les identifiants de l'utilisateur (Admin, Enseignant, Étudiant) et génère un jeton JWT Bearer d'une durée de validité de 24h."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Authentification réussie avec retour du token JWT et du profil",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = LoginResponse.class))
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "Erreur de validation des champs email ou mot de passe",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Identifiants invalides (email ou mot de passe incorrect)",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))
            ),
            @ApiResponse(
                    responseCode = "429",
                    description = "Trop de tentatives échouées pour cet email depuis cette adresse IP (en-tête Retry-After)",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))
            )
    })
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> authenticateUser(@Valid @RequestBody LoginRequest loginRequest,
                                                          HttpServletRequest request, HttpServletResponse httpResponse) {
        // Adresse de la connexion TCP : derrière un reverse proxy, configurer server.forward-headers-strategy
        // IP du client : derrière un reverse proxy, celle transmise par le proxy si FORWARD_HEADERS_STRATEGY=native
        String ip = request.getRemoteAddr();
        // Essai compté avant la vérification du mot de passe, atomiquement : des requêtes simultanées ne passent
        // pas toutes avant le blocage (429 au-delà du seuil)
        tentativesConnexionService.reserverTentative(loginRequest.getEmail(), ip);

        // Échec : AuthenticationException (401), déjà compté par la réservation ci-dessus
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginRequest.getEmail(), loginRequest.getMotDePasse())
        );
        tentativesConnexionService.reinitialiser(loginRequest.getEmail(), ip);

        String jwt = jwtUtils.generateJwtToken(authentication);

        UserDetailsImpl userDetails = (UserDetailsImpl) authentication.getPrincipal();

        // Date de dernière connexion, sans toucher à l'audit du compte
        utilisateurRepository.enregistrerConnexion(userDetails.getId(), LocalDateTime.now(clock));

        LoginResponse response = new LoginResponse(
                jwt,
                userDetails.getId(),
                userDetails.getNom(),
                userDetails.getPrenom(),
                userDetails.getUsername(),
                userDetails.getRole()
        );

        response.setMotDePasseProvisoire(userDetails.isMotDePasseProvisoire());
        // Le navigateur reçoit le jeton dans un cookie HttpOnly ; le corps le renvoie encore pour les clients d'API.
        cookieJeton.poser(request, httpResponse, jwt);
        return ResponseEntity.ok(response);
    }

    @Operation(
            summary = "Consulter le profil de l'utilisateur connecté",
            description = "Retourne les informations du compte actuellement authentifié via l'en-tête Authorization: Bearer <token>."
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Profil utilisateur récupéré avec succès",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = LoginResponse.class))
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "Non authentifié ou jeton JWT manquant/expiré",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))
            )
    })
    @GetMapping("/me")
    public ResponseEntity<LoginResponse> getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetailsImpl)) {
            return ResponseEntity.status(401).build();
        }

        UserDetailsImpl userDetails = (UserDetailsImpl) authentication.getPrincipal();
        LoginResponse response = new LoginResponse(
                null,
                userDetails.getId(),
                userDetails.getNom(),
                userDetails.getPrenom(),
                userDetails.getUsername(),
                userDetails.getRole()
        );

        response.setMotDePasseProvisoire(userDetails.isMotDePasseProvisoire());
        return ResponseEntity.ok(response);
    }
}
