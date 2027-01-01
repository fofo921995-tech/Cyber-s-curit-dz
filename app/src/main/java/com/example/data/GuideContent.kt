package com.example.data

import com.example.model.GuideTopic

object GuideContent {
    val topics: List<GuideTopic> = listOf(
        GuideTopic(
            id = "hsts",
            title = "Strict-Transport-Security (HSTS)",
            headerName = "HSTS",
            priorityLabel = "Essentiel",
            shortDescription = "Force les navigateurs à n'utiliser que HTTPS pendant une durée définie.",
            whyItMatters = "Protège les visiteurs contre les tentatives de rétrogradation vers HTTP en clair sur des réseaux Wi-Fi publics ou compromis.",
            recommendedValue = "max-age=31536000; includeSubDomains; preload",
            nginxConfig = "add_header Strict-Transport-Security \"max-age=31536000; includeSubDomains; preload\" always;",
            apacheConfig = "Header always set Strict-Transport-Security \"max-age=31536000; includeSubDomains; preload\""
        ),
        GuideTopic(
            id = "csp",
            title = "Content-Security-Policy (CSP)",
            headerName = "CSP",
            priorityLabel = "Essentiel",
            shortDescription = "Contrôle strictement les sources autorisées de scripts, styles, images et iframes.",
            whyItMatters = "Réduit drastiquement l'impact d'une injection de script (XSS) en bloquant les chargements non prévus et l'exécution en ligne.",
            recommendedValue = "default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'",
            nginxConfig = "add_header Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'\" always;",
            apacheConfig = "Header always set Content-Security-Policy \"default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'\""
        ),
        GuideTopic(
            id = "xfo",
            title = "Protection anti-clickjacking",
            headerName = "X-Frame-Options",
            priorityLabel = "Recommandé",
            shortDescription = "Empêche l'intégration de vos pages dans une iframe d'un site tiers.",
            whyItMatters = "Évite qu'un attaquant ne superpose une page piégée invisible pour détourner les clics des utilisateurs.",
            recommendedValue = "DENY (ou SAMEORIGIN)",
            nginxConfig = "add_header X-Frame-Options \"DENY\" always;",
            apacheConfig = "Header always set X-Frame-Options \"DENY\""
        ),
        GuideTopic(
            id = "nosniff",
            title = "X-Content-Type-Options",
            headerName = "nosniff",
            priorityLabel = "Recommandé",
            shortDescription = "Interdit au navigateur de deviner le type MIME d'une ressource.",
            whyItMatters = "Empêche qu'un fichier non exécutable (image, texte, téléversement) soit interprété par erreur comme du JavaScript ou du HTML.",
            recommendedValue = "nosniff",
            nginxConfig = "add_header X-Content-Type-Options \"nosniff\" always;",
            apacheConfig = "Header always set X-Content-Type-Options \"nosniff\""
        ),
        GuideTopic(
            id = "referrer",
            title = "Referrer-Policy",
            headerName = "Referrer",
            priorityLabel = "Confidentialité",
            shortDescription = "Limite l'URL de provenance envoyée lors des clics vers d'autres domaines.",
            whyItMatters = "Évite de fuiter des identifiants, chemins d'administration ou jetons présents dans la barre d'adresse vers des services externes.",
            recommendedValue = "strict-origin-when-cross-origin",
            nginxConfig = "add_header Referrer-Policy \"strict-origin-when-cross-origin\" always;",
            apacheConfig = "Header always set Referrer-Policy \"strict-origin-when-cross-origin\""
        ),
        GuideTopic(
            id = "cookies",
            title = "Sécurité des cookies",
            headerName = "Set-Cookie",
            priorityLabel = "Session",
            shortDescription = "Drapeaux Secure, HttpOnly et SameSite indispensables pour les sessions.",
            whyItMatters = "Secure interdit l'envoi en HTTP clair, HttpOnly bloque la lecture via JavaScript et SameSite limite les requêtes inter-sites (CSRF).",
            recommendedValue = "Secure; HttpOnly; SameSite=Lax",
            nginxConfig = "proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";",
            apacheConfig = "Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax"
        ),
        GuideTopic(
            id = "permissions",
            title = "Permissions-Policy",
            headerName = "Permissions",
            priorityLabel = "Défense",
            shortDescription = "Désactive les API navigateur inutilisées (caméra, micro, géolocalisation).",
            whyItMatters = "Protège les utilisateurs si une dépendance tierce ou une iframe intégrée tente d'accéder aux capteurs de l'appareil.",
            recommendedValue = "camera=(), microphone=(), geolocation=()",
            nginxConfig = "add_header Permissions-Policy \"camera=(), microphone=(), geolocation=()\" always;",
            apacheConfig = "Header always set Permissions-Policy \"camera=(), microphone=(), geolocation=()\""
        ),
        GuideTopic(
            id = "securitytxt",
            title = "Fichier security.txt (RFC 9116)",
            headerName = "security.txt",
            priorityLabel = "Gouvernance",
            shortDescription = "Point de contact clair pour le signalement responsable de failles.",
            whyItMatters = "Permet aux chercheurs en sécurité de joindre rapidement votre équipe avant toute divulgation publique.",
            recommendedValue = "/.well-known/security.txt",
            nginxConfig = "location = /.well-known/security.txt {\n  default_type text/plain;\n}",
            apacheConfig = "# Placer dans .well-known/security.txt avec Contact: et Expires:"
        )
    )

    val checklistItems: List<com.example.model.ChecklistItem> = listOf(
        com.example.model.ChecklistItem(
            id = "owasp_a01_authz",
            code = "OWASP A01",
            title = "Contrôle d'accès côté serveur",
            description = "Chaque route privée ou ressource utilisateur vérifie l'identité et les droits côté serveur.",
            recommendation = "Appliquez le principe du moindre privilège par défaut et refusez tout accès sans vérification explicite de propriété.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a02_crypto",
            code = "OWASP A02",
            title = "Hachage robuste des mots de passe",
            description = "Les mots de passe ne sont jamais stockés en clair ni chiffrés avec MD5/SHA-1.",
            recommendation = "Utilisez Argon2id, scrypt ou bcrypt avec un sel unique par utilisateur et des paramètres adaptés.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a03_injection",
            code = "OWASP A03",
            title = "Requêtes paramétrées & validation",
            description = "Toutes les requêtes SQL/NoSQL et entrées utilisateur sont paramétrées et validées côté serveur.",
            recommendation = "Utilisez systématiquement des requêtes préparées ou un ORM sûr ; évitez la concaténation de chaînes SQL.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a05_misconfig",
            code = "OWASP A05",
            title = "En-têtes HTTP défensifs activés",
            description = "HSTS, CSP, X-Content-Type-Options, X-Frame-Options et Referrer-Policy sont configurés.",
            recommendation = "Déployez la configuration générée dans l'onglet Générateur puis vérifiez votre site avec le Scanner.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a06_deps",
            code = "OWASP A06",
            title = "Dépendances et serveur à jour",
            description = "Les bibliothèques, CMS, frameworks et correctifs système sont maintenus à jour.",
            recommendation = "Activez les audits automatiques de dépendances (ex. Dependabot, npm/gradle audit) en CI.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a07_session",
            code = "OWASP A07",
            title = "Sessions sécurisées & MFA",
            description = "Cookies marqués Secure, HttpOnly et SameSite, avec authentification multifacteur pour les comptes sensibles.",
            recommendation = "Limitez la durée des sessions inactives et régénérez l'identifiant de session après chaque connexion.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a09_logging",
            code = "OWASP A09",
            title = "Journalisation sans données sensibles",
            description = "Les échecs de connexion et erreurs critiques sont journalisés sans jamais écrire de mots de passe ni jetons.",
            recommendation = "Centralisez les logs, configurez des alertes d'anomalie et masquez toute donnée personnelle ou secrète.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "pci_tokenization",
            code = "PCI-DSS 3",
            title = "Aucun stockage brut de carte bancaire",
            description = "Les numéros de carte (PAN) et codes CVV ne transitent ni ne sont stockés sur votre base de données.",
            recommendation = "Déléguez le paiement à un prestataire certifié PCI-DSS via champs hébergés (iframe) et tokenisation.",
            category = com.example.model.ChecklistCategory.PCI_DSS
        ),
        com.example.model.ChecklistItem(
            id = "pci_secrets",
            code = "PCI-DSS 3.5",
            title = "Clés API et secrets hors du code source",
            description = "Aucune clé privée, clé de paiement ou mot de passe de base de données n'est intégré dans le dépôt Git.",
            recommendation = "Utilisez un gestionnaire de secrets ou des variables d'environnement serveur avec rotation régulière.",
            category = com.example.model.ChecklistCategory.PCI_DSS
        ),
        com.example.model.ChecklistItem(
            id = "pci_segmentation",
            code = "PCI-DSS 1",
            title = "Cloisonnement réseau & base privée",
            description = "La base de données et les panneaux d'administration ne sont pas exposés publiquement sur Internet.",
            recommendation = "Restreignez l'accès aux ports d'administration via VPN ou liste d'IP et activez un pare-feu applicatif (WAF).",
            category = com.example.model.ChecklistCategory.PCI_DSS
        ),
        com.example.model.ChecklistItem(
            id = "pci_tls",
            code = "PCI-DSS 4",
            title = "TLS 1.2 / 1.3 obligatoire partout",
            description = "Tout flux contenant des données utilisateur ou de paiement utilise exclusivement TLS 1.2 ou 1.3.",
            recommendation = "Désactivez SSLv3, TLS 1.0 et TLS 1.1 et surveillez le renouvellement automatique du certificat.",
            category = com.example.model.ChecklistCategory.INFRA
        ),
        com.example.model.ChecklistItem(
            id = "infra_backups",
            code = "INFRA 01",
            title = "Sauvegardes chiffrées et testées",
            description = "Des sauvegardes automatisées, chiffrées et isolées sont testées régulièrement pour la restauration.",
            recommendation = "Appliquez la règle 3-2-1 et vérifiez périodiquement la procédure de reprise après incident.",
            category = com.example.model.ChecklistCategory.INFRA
        ),
        com.example.model.ChecklistItem(
            id = "infra_rate_limit",
            code = "INFRA 02",
            title = "Limitation de débit (Rate Limiting)",
            description = "Les endpoints de connexion, d'inscription et d'API limitent les requêtes répétées abusives.",
            recommendation = "Configurez un rate limiting par IP/compte sur votre reverse proxy ou passerelle API.",
            category = com.example.model.ChecklistCategory.INFRA
        )
    )
}

object HardeningConfigGenerator {
    private const val CSP_VALUE =
        "default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; img-src 'self' data: https:; upgrade-insecure-requests"

    fun generateNginx(options: com.example.model.HardeningOptions): String = buildString {
        appendLine("# Configuration Nginx défensive — 213 WebGuard")
        if (options.hideServerTokens) {
            appendLine("server_tokens off;")
            appendLine("proxy_hide_header X-Powered-By;")
        }
        appendLine("ssl_protocols TLSv1.2 TLSv1.3;")
        if (options.enableHsts) {
            val preload = if (options.enableHstsPreload) "; preload" else ""
            appendLine("add_header Strict-Transport-Security \"max-age=31536000; includeSubDomains$preload\" always;")
        }
        if (options.enableCsp) {
            appendLine("add_header Content-Security-Policy \"$CSP_VALUE\" always;")
        }
        if (options.enableNosniff) {
            appendLine("add_header X-Content-Type-Options \"nosniff\" always;")
        }
        if (options.enableXfoDeny) {
            appendLine("add_header X-Frame-Options \"DENY\" always;")
        }
        if (options.enableReferrerStrict) {
            appendLine("add_header Referrer-Policy \"strict-origin-when-cross-origin\" always;")
        }
        if (options.enablePermissionsPolicy) {
            appendLine("add_header Permissions-Policy \"camera=(), microphone=(), geolocation=()\" always;")
        }
        if (options.enableCoopCorp) {
            appendLine("add_header Cross-Origin-Opener-Policy \"same-origin\" always;")
            appendLine("add_header Cross-Origin-Resource-Policy \"same-origin\" always;")
        }
        appendLine("proxy_cookie_path / \"/; Secure; HttpOnly; SameSite=Lax\";")
    }.trimEnd()

    fun generateApache(options: com.example.model.HardeningOptions): String = buildString {
        appendLine("# Configuration Apache défensive — 213 WebGuard")
        if (options.hideServerTokens) {
            appendLine("ServerTokens Prod")
            appendLine("ServerSignature Off")
            appendLine("Header unset X-Powered-By")
        }
        appendLine("SSLProtocol -all +TLSv1.2 +TLSv1.3")
        if (options.enableHsts) {
            val preload = if (options.enableHstsPreload) "; preload" else ""
            appendLine("Header always set Strict-Transport-Security \"max-age=31536000; includeSubDomains$preload\"")
        }
        if (options.enableCsp) {
            appendLine("Header always set Content-Security-Policy \"$CSP_VALUE\"")
        }
        if (options.enableNosniff) {
            appendLine("Header always set X-Content-Type-Options \"nosniff\"")
        }
        if (options.enableXfoDeny) {
            appendLine("Header always set X-Frame-Options \"DENY\"")
        }
        if (options.enableReferrerStrict) {
            appendLine("Header always set Referrer-Policy \"strict-origin-when-cross-origin\"")
        }
        if (options.enablePermissionsPolicy) {
            appendLine("Header always set Permissions-Policy \"camera=(), microphone=(), geolocation=()\"")
        }
        if (options.enableCoopCorp) {
            appendLine("Header always set Cross-Origin-Opener-Policy \"same-origin\"")
            appendLine("Header always set Cross-Origin-Resource-Policy \"same-origin\"")
        }
        appendLine("Header edit Set-Cookie ^(.*)$ \$1;HttpOnly;Secure;SameSite=Lax")
    }.trimEnd()

    fun generateExpress(options: com.example.model.HardeningOptions): String = buildString {
        appendLine("// Middleware Express (Node.js) défensif — 213 WebGuard")
        appendLine("app.use((req, res, next) => {")
        if (options.hideServerTokens) {
            appendLine("  res.removeHeader('X-Powered-By');")
        }
        if (options.enableHsts) {
            val preload = if (options.enableHstsPreload) "; preload" else ""
            appendLine("  res.setHeader('Strict-Transport-Security', 'max-age=31536000; includeSubDomains$preload');")
        }
        if (options.enableCsp) {
            appendLine("  res.setHeader('Content-Security-Policy', \"$CSP_VALUE\");")
        }
        if (options.enableNosniff) {
            appendLine("  res.setHeader('X-Content-Type-Options', 'nosniff');")
        }
        if (options.enableXfoDeny) {
            appendLine("  res.setHeader('X-Frame-Options', 'DENY');")
        }
        if (options.enableReferrerStrict) {
            appendLine("  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');")
        }
        if (options.enablePermissionsPolicy) {
            appendLine("  res.setHeader('Permissions-Policy', 'camera=(), microphone=(), geolocation=()');")
        }
        if (options.enableCoopCorp) {
            appendLine("  res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');")
            appendLine("  res.setHeader('Cross-Origin-Resource-Policy', 'same-origin');")
        }
        appendLine("  next();")
        appendLine("});")
    }.trimEnd()
}

