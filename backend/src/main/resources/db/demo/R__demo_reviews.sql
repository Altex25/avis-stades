DROP TABLE IF EXISTS demo_review;

DELETE FROM review WHERE demo;

INSERT INTO user_account (id, pseudo, email, password_hash, status, terms_version, terms_accepted_at, created_at, verified_at)
SELECT ('00000000-0000-4000-8000-00000000000' || n)::uuid, pseudo, 'demo-' || n || '@demo.invalid',
       '{bcrypt}!', 'VERIFIED', '2026-12-07-provisional',
       '2026-08-01T10:00:00Z', '2026-08-01T10:00:00Z', '2026-08-01T10:00:00Z'
FROM (VALUES (1, 'Demo-Tribune'), (2, 'Demo-Virage'), (3, 'Demo-Fauteuil'), (4, 'Demo-Famille')) AS account (n, pseudo)
ON CONFLICT DO NOTHING;

CREATE TEMPORARY TABLE demo_review (
    n INTEGER, slug TEXT, author INTEGER, visited_on DATE, published_at TIMESTAMP WITH TIME ZONE, status TEXT,
    atmosphere INTEGER, catering INTEGER, access INTEGER, comfort INTEGER, value_for_money INTEGER, reduced_mobility INTEGER,
    transport NUMERIC, ticket NUMERIC, lodging NUMERIC, food NUMERIC, other NUMERIC, comment TEXT
);

INSERT INTO demo_review VALUES
(1, 'stade-bollaert-delelis', 1, '2026-08-23', '2026-08-25T18:12:00Z', 'PUBLISHED', 5, 3, 4, 3, 4, NULL, 24.50, 30, NULL, 11.50, NULL, 'Ambiance portée par toute la tribune. La gare est à un quart d''heure à pied, le chemin est bien indiqué.'),
(2, 'stade-bollaert-delelis', 3, '2026-08-23', '2026-08-26T09:40:00Z', 'PUBLISHED', 5, 3, 4, 4, 4, 4, 18, 15, NULL, 9, NULL, 'Places pour fauteuils bien situées, avec une vue dégagée. L''accompagnateur est assis à côté.'),
(3, 'stade-bollaert-delelis', 4, '2026-09-13', '2026-09-14T17:05:00Z', 'PUBLISHED', 4, 2, 3, 3, 3, 3, 42, 68, NULL, 31, 12, 'Venus à quatre, dont deux enfants. Longue attente à la buvette à la mi-temps : mieux vaut manger avant.'),
(4, 'stade-bollaert-delelis', 2, '2026-09-13', '2026-09-16T20:30:00Z', 'PUBLISHED', 5, 4, 3, 3, 4, NULL, 12, 25, NULL, 8.50, NULL, 'Stationnement difficile à moins d''une heure du match. Le reste était parfait.'),
(5, 'stade-bollaert-delelis', 1, '2026-10-04', '2026-10-05T07:55:00Z', 'PUBLISHED', 5, 3, 4, 3, 4, 4, 24.50, 30, NULL, 10, NULL, NULL),
(6, 'stade-bollaert-delelis', 3, '2026-10-04', '2026-10-06T12:20:00Z', 'PUBLISHED', 4, 3, 4, 4, 4, 4, NULL, NULL, NULL, NULL, NULL, 'Rampe d''accès en bon état et personnel disponible à l''entrée. Toilettes adaptées propres.'),
(7, 'stade-bollaert-delelis', 2, '2026-10-25', '2026-10-26T19:45:00Z', 'PUBLISHED', 5, 3, 3, 2, 3, 3, 65, 35, 58, 24, NULL, 'Déplacement sur deux jours. Hôtel réservé tard, donc cher.'),
(8, 'stade-bollaert-delelis', 4, '2026-10-25', '2026-10-28T16:10:00Z', 'PUBLISHED', 4, 3, 4, 3, 4, NULL, 20, 54, NULL, 22, 8, 'Bon accueil des familles. Prévoir des bouchons d''oreilles pour les plus petits.'),
(9, 'stade-bollaert-delelis', 1, '2026-11-08', '2026-11-09T08:30:00Z', 'PUBLISHED', 5, 4, 4, 3, 4, 4, 24.50, 30, NULL, 12, NULL, 'Toujours un plaisir. La sortie se fait plus vite par le côté de la gare.'),
(10, 'stade-bollaert-delelis', 3, '2026-11-08', '2026-11-11T10:15:00Z', 'PUBLISHED', 5, 3, 3, 4, 4, 3, 18, 15, NULL, 7.50, NULL, 'L''ascenseur était en panne ce jour-là. Un autre accès a été proposé, mais il a fallu attendre vingt minutes.'),
(11, 'stade-bollaert-delelis', 2, '2026-11-29', '2026-11-30T21:00:00Z', 'PUBLISHED', 5, 3, 3, 3, 4, 4, NULL, NULL, NULL, NULL, NULL, 'Froid et pluie, mais les gradins sont couverts.'),
(12, 'stade-bollaert-delelis', 4, '2026-12-13', '2026-12-14T17:25:00Z', 'PUBLISHED', 4, 3, 4, 3, 3, 5, 20, 54, NULL, 25, NULL, E'Billetterie simple et contrôles rapides.\nLe parking relais est pratique, la navette passe toutes les dix minutes.'),
(13, 'stade-bollaert-delelis', 1, '2026-12-13', '2026-12-15T11:00:00Z', 'HIDDEN', 1, 1, 1, 1, 1, 1, 900, 900, 900, 900, 900, 'Avis de démonstration masqué.'),
(14, 'stade-pierre-mauroy', 1, '2026-08-30', '2026-08-31T18:00:00Z', 'PUBLISHED', 4, 3, 5, 5, 3, 5, 14, 35, NULL, 13, NULL, 'Métro à dix minutes à pied. Sièges confortables et toit fermé un soir de pluie.'),
(15, 'stade-pierre-mauroy', 3, '2026-09-20', '2026-09-21T09:10:00Z', 'PUBLISHED', 3, 3, 5, 5, 3, 5, 16, 20, NULL, 10, NULL, 'Ascenseurs nombreux, cheminement sans marche depuis le métro. Je recommande.'),
(16, 'stade-pierre-mauroy', 4, '2026-10-18', '2026-10-20T19:30:00Z', 'PUBLISHED', 4, 4, 4, 5, 3, NULL, 26, 92, NULL, 38, NULL, 'Très bonne visibilité, même depuis le haut. Restauration variée mais chère.'),
(17, 'stade-pierre-mauroy', 2, '2026-11-22', '2026-11-23T07:45:00Z', 'PUBLISHED', 4, 3, 4, 4, 3, 4, 38, 35, NULL, 15, NULL, 'Attente au métro après le match : compter une demi-heure.'),
(18, 'stade-pierre-mauroy', 3, '2026-12-06', '2026-12-08T13:50:00Z', 'PUBLISHED', 4, 3, 5, 5, 4, 5, NULL, NULL, NULL, NULL, NULL, NULL),
(19, 'parc-des-princes', 2, '2026-09-06', '2026-09-07T20:15:00Z', 'PUBLISHED', 5, 3, 5, 4, 2, 3, 48, 85, 95, 34, NULL, 'Accès très simple en métro. Tout est cher autour du stade.'),
(20, 'parc-des-princes', 1, '2026-10-11', '2026-10-13T08:20:00Z', 'PUBLISHED', 5, 3, 4, 4, 2, NULL, 52, 90, NULL, 28, NULL, 'Belle acoustique. Réserver son billet de train tôt change tout au budget.'),
(21, 'parc-des-princes', 4, '2026-11-15', '2026-11-16T18:40:00Z', 'PUBLISHED', 4, 3, 4, 4, 2, 4, 96, 180, 110, 62, 15, 'Une belle sortie en famille, mais un budget à prévoir longtemps à l''avance.'),
(22, 'parc-des-princes', 3, '2026-12-05', '2026-12-07T10:05:00Z', 'PUBLISHED', 4, 3, 3, 4, 3, 3, 44, 40, NULL, 18, NULL, 'Toutes les stations proches ne sont pas accessibles en fauteuil : préparer son trajet.'),
(23, 'stade-velodrome', 2, '2026-09-27', '2026-09-29T19:00:00Z', 'PUBLISHED', 5, 4, 4, 4, 4, 4, 120, 45, 74, 36, NULL, 'Un voyage long, une ambiance à vivre au moins une fois.'),
(24, 'stade-velodrome', 1, '2026-11-01', '2026-11-03T09:35:00Z', 'PUBLISHED', 5, 3, 4, 4, 3, NULL, 135, 45, 80, 41, NULL, 'Métro direct depuis la gare. Prévoir une nuit sur place.'),
(25, 'stade-du-hainaut', 4, '2026-09-19', '2026-09-20T17:15:00Z', 'PUBLISHED', 3, 3, 4, 4, 5, 4, 15, 40, NULL, 19, NULL, 'Prix très raisonnables et tramway à côté.'),
(26, 'stade-du-hainaut', 3, '2026-11-14', '2026-11-15T10:50:00Z', 'PUBLISHED', 3, 3, 5, 4, 5, 5, 12, 10, NULL, 8, NULL, 'Tramway accessible et places de stationnement réservées près de l''entrée.');

INSERT INTO review (id, stadium_id, author_id, visited_on, published_at, status, comment, demo)
SELECT ('00000000-0000-4000-9000-' || lpad(d.n::text, 12, '0'))::uuid, s.id,
       ('00000000-0000-4000-8000-00000000000' || d.author)::uuid, d.visited_on, d.published_at, d.status, d.comment, TRUE
FROM demo_review d JOIN stadium s ON s.slug = d.slug;

UPDATE review r SET transport_mode = given.mode
FROM (VALUES
    (1, 'TRAIN'), (2, 'CAR'), (3, 'CAR'), (4, 'CAR'), (5, 'TRAIN'), (7, 'CARPOOL'), (8, 'CAR'), (9, 'TRAIN'), (10, 'CAR'),
    (12, 'CAR'), (14, 'PUBLIC_TRANSPORT'), (15, 'PUBLIC_TRANSPORT'), (16, 'CAR'), (17, 'PUBLIC_TRANSPORT'), (19, 'TRAIN'),
    (20, 'TRAIN'), (21, 'CAR'), (22, 'TRAIN'), (23, 'PLANE'), (24, 'TRAIN'), (25, 'CARPOOL'), (26, 'SUPPORTER_COACH')
) AS given (n, mode)
WHERE r.id = ('00000000-0000-4000-9000-' || lpad(given.n::text, 12, '0'))::uuid;

INSERT INTO review_rating (review_id, criterion, value)
SELECT r.id, given.criterion, given.value
FROM demo_review d
JOIN review r ON r.id = ('00000000-0000-4000-9000-' || lpad(d.n::text, 12, '0'))::uuid
CROSS JOIN LATERAL (VALUES
    ('ATMOSPHERE', d.atmosphere), ('CATERING', d.catering), ('ACCESS', d.access), ('COMFORT', d.comfort),
    ('VALUE_FOR_MONEY', d.value_for_money), ('REDUCED_MOBILITY', d.reduced_mobility)) AS given (criterion, value)
WHERE given.value IS NOT NULL;

INSERT INTO review_cost (review_id, type, amount)
SELECT r.id, given.type, given.amount
FROM demo_review d
JOIN review r ON r.id = ('00000000-0000-4000-9000-' || lpad(d.n::text, 12, '0'))::uuid
CROSS JOIN LATERAL (VALUES
    ('TRANSPORT', d.transport), ('TICKET', d.ticket), ('LODGING', d.lodging), ('FOOD', d.food), ('OTHER', d.other)
) AS given (type, amount)
WHERE given.amount IS NOT NULL;

DROP TABLE demo_review;
