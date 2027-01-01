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
}
