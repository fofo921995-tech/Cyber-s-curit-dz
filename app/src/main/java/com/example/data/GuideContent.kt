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
            code = "OWASP 2025 A01",
            title = "Contrôle d'accès & protection SSRF",
            description = "Chaque route privée vérifie les droits côté serveur et les requêtes sortantes filtrent les adresses locales/privées.",
            recommendation = "Appliquez le moindre privilège par défaut, vérifiez la propriété des ressources et bloquez les IP privées/métadonnées (SSRF).",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a05_misconfig",
            code = "OWASP 2025 A02",
            title = "Configuration de sécurité & en-têtes HTTP",
            description = "Aucun compte par défaut, ports inutiles fermés, et en-têtes HSTS, CSP, nosniff, X-Frame-Options actifs.",
            recommendation = "Déployez la configuration générée dans l'onglet Générateur et supprimez les services ou interfaces d'administration exposés.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a06_deps",
            code = "OWASP 2025 A03",
            title = "Chaîne logistique, CMS & plugins à jour",
            description = "Les bibliothèques, CMS (WordPress, etc.), plugins et dépendances tierces sont inventoriés et mis à jour sans délai.",
            recommendation = "Maintenez un SBOM, activez l'audit automatique des dépendances en CI et supprimez les plugins inutilisés.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a02_crypto",
            code = "OWASP 2025 A04",
            title = "Défaillances cryptographiques (TLS & hachage)",
            description = "HTTPS/TLS 1.2+ obligatoire partout et mots de passe hachés avec Argon2id, scrypt ou bcrypt.",
            recommendation = "Ne stockez jamais de secrets ou données bancaires en clair ; utilisez TLS 1.3 et une gestion de clés robuste.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a03_injection",
            code = "OWASP 2025 A05",
            title = "Protection contre les injections (SQLi / XSS)",
            description = "Toutes les requêtes SQL/NoSQL sont paramétrées et les sorties HTML encodées avec une CSP stricte.",
            recommendation = "Utilisez des requêtes préparées côté serveur, échappez les contextes HTML/JS et évitez 'unsafe-inline' dans la CSP.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_2025_a06_design",
            code = "OWASP 2025 A06",
            title = "Conception sécurisée & limites métier",
            description = "L'architecture et les flux métier intègrent des quotas, limites de tentatives et contrôles anti-abus dès la conception.",
            recommendation = "Effectuez une modélisation des menaces et limitez les actions sensibles (codes promo, OTP, réinitialisation).",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a07_session",
            code = "OWASP 2025 A07",
            title = "Authentification robuste, 2FA & sessions",
            description = "Politique de mots de passe forts, double authentification (2FA) et cookies Secure, HttpOnly et SameSite.",
            recommendation = "Activez la 2FA sur les comptes sensibles, régénérez l'ID de session à la connexion et limitez les tentatives.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_2025_a08_integrity",
            code = "OWASP 2025 A08",
            title = "Intégrité des logiciels, CI/CD & scripts (SRI)",
            description = "Les mises à jour et paquets sont signés et les scripts externes utilisent Subresource Integrity (SRI).",
            recommendation = "Ajoutez l'attribut integrity=\"sha384-...\" sur les scripts CDN et sécurisez vos pipelines CI/CD.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_a09_logging",
            code = "OWASP 2025 A09",
            title = "Journalisation & alertes sans fuite de secrets",
            description = "Les tentatives suspectes et erreurs critiques déclenchent des alertes sans jamais enregistrer de mots de passe ou jetons.",
            recommendation = "Centralisez les journaux, configurez des alertes temps réel et masquez toute donnée sensible.",
            category = com.example.model.ChecklistCategory.OWASP
        ),
        com.example.model.ChecklistItem(
            id = "owasp_2025_a10_exceptions",
            code = "OWASP 2025 A10",
            title = "Gestion sûre des conditions exceptionnelles",
            description = "En cas d'erreur ou d'entrée anormale, le serveur échoue de manière fermée (fail-closed) sans trace technique visible.",
            recommendation = "Désactivez le mode debug en production, interceptez les exceptions et renvoyez des pages d'erreur génériques.",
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

