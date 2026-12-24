package bj.meteo.benin;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.Normalizer;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int VERT = 0xFF008751, JAUNE = 0xFFFCD116, ROUGE = 0xFFE8112D;

    private final ExecutorService reseau = Executors.newFixedThreadPool(3);
    private final Handler ecran = new Handler(Looper.getMainLooper());
    private LinearLayout contenu;
    private ProgressBar progression;
    private TextView meteo, titreListe;
    private Button actualiserBtn, partagerBtn, retourBtn;
    private ScrollView defilement;
    private JSONObject choisi;
    private int demandeMeteo = 0, demandeRecherche = 0, enCours = 0;

    private final Runnable auto = new Runnable() {
        @Override public void run() {
            if (choisi != null) chargerMeteo(choisi);
            ecran.postDelayed(this, 10 * 60 * 1000);
        }
    };

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        LinearLayout page = colonne();
        page.setBackgroundColor(0xFFF2F6F4);

        TextView titre = texte("Météo Bénin", 26);
        titre.setTextColor(Color.WHITE);
        titre.setBackgroundColor(VERT);
        page.addView(titre);

        progression = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progression.setIndeterminate(true);
        progression.setIndeterminateTintList(ColorStateList.valueOf(ROUGE));
        progression.setVisibility(View.INVISIBLE);
        page.addView(progression);

        LinearLayout corps = colonne();
        corps.setPadding(30, 10, 30, 30);

        EditText saisie = new EditText(this);
        saisie.setHint("Ville ou village");
        saisie.setSingleLine(true);
        corps.addView(saisie);
        corps.addView(bouton("🔍 Rechercher", VERT, v -> chercher(saisie.getText().toString().trim())));

        meteo = texte("Choisissez un lieu.", 19);
        meteo.setBackground(fond(Color.WHITE));
        corps.addView(meteo, marges());

        actualiserBtn = bouton("🔄 Actualiser", VERT, v -> chargerMeteo(choisi));
        partagerBtn = bouton("📤 Partager", ROUGE, v -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, meteo.getText().toString());
            startActivity(Intent.createChooser(i, "Partager la météo"));
        });
        actualiserBtn.setVisibility(View.GONE);
        partagerBtn.setVisibility(View.GONE);
        corps.addView(actualiserBtn, marges());
        corps.addView(partagerBtn, marges());

        retourBtn = bouton("⬅ Départements", 0xFF455A64, v -> afficherDepartements());
        corps.addView(retourBtn, marges());
        titreListe = texte("", 20);
        corps.addView(titreListe);
        contenu = colonne();
        corps.addView(contenu);

        defilement = new ScrollView(this);
        defilement.addView(corps);
        page.addView(defilement);
        setContentView(page);
        afficherDepartements();
    }

    private void afficherDepartements() {
        demandeRecherche++;
        contenu.removeAllViews();
        retourBtn.setVisibility(View.GONE);
        titreListe.setText("Les 12 départements");
        for (String[] d : Departements.DONNEES) {
            contenu.addView(bouton(d[0] + " (" + (d.length - 1) + ")", JAUNE, v -> afficherCommunes(d)), marges());
        }
    }

    private void afficherCommunes(String[] d) {
        demandeRecherche++;
        contenu.removeAllViews();
        retourBtn.setVisibility(View.VISIBLE);
        titreListe.setText("Communes : " + d[0]);
        for (int i = 1; i < d.length; i++) {
            String commune = d[i];
            contenu.addView(bouton("📍 " + commune, VERT, v -> ouvrirCommune(commune, d[0])), marges());
        }
    }

    private static String simple(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("[^A-Za-z]", "")
                .toLowerCase().replace('k', 'c');
    }

    private JSONArray geocoder(String nom) throws Exception {
        return telecharger("https://geocoding-api.open-meteo.com/v1/search?name="
                + URLEncoder.encode(nom, "UTF-8") + "&count=50&language=fr&countryCode=BJ")
                .optJSONArray("results");
    }

    private void ouvrirCommune(String commune, String departement) {
        final int numero = ++demandeMeteo;
        choisi = null;
        debut("Localisation de " + commune + "...");
        reseau.execute(() -> {
            JSONObject trouve = null;
            try {
                JSONArray res = geocoder(commune);
                if (res == null) res = geocoder(commune.replace('-', ' '));
                for (int i = 0; res != null && i < res.length(); i++) {
                    JSONObject l = res.getJSONObject(i);
                    if (simple(l.optString("admin1")).contains(simple(departement))) {
                        trouve = l;
                        break;
                    }
                }
            } catch (Exception ignore) { }
            final JSONObject lieu = trouve;
            ecran.post(() -> {
                fin();
                if (numero != demandeMeteo) return;
                if (lieu == null) meteo.setText(commune + " : introuvable. Vérifiez Internet ou essayez la recherche.");
                else chargerMeteo(lieu);
            });
        });
    }

    private void chercher(String nom) {
        if (nom.length() < 2) {
            Toast.makeText(this, "Tapez au moins 2 lettres", Toast.LENGTH_SHORT).show();
            return;
        }
        final int numero = ++demandeRecherche;
        progression.setVisibility(View.VISIBLE);
        enCours++;
        reseau.execute(() -> {
            JSONArray r = null;
            boolean erreur = false;
            try { r = geocoder(nom); } catch (Exception e) { erreur = true; }
            final JSONArray res = r;
            final boolean echec = erreur;
            ecran.post(() -> {
                fin();
                if (numero != demandeRecherche) return;
                contenu.removeAllViews();
                retourBtn.setVisibility(View.VISIBLE);
                titreListe.setText(echec ? "Erreur de connexion" : res == null ? "Aucun lieu trouvé" : "Résultats");
                for (int i = 0; res != null && i < res.length(); i++) {
                    JSONObject l = res.optJSONObject(i);
                    contenu.addView(bouton("📍 " + l.optString("name") + " — " + l.optString("admin1"),
                            VERT, v -> chargerMeteo(l)), marges());
                }
            });
        });
    }

    private void chargerMeteo(JSONObject lieu) {
        choisi = lieu;
        final int numero = ++demandeMeteo;
        debut("Chargement de la météo...");
        defilement.smoothScrollTo(0, 0);
        reseau.execute(() -> {
            String t;
            boolean ok = false;
            try {
                JSONObject m = telecharger("https://api.open-meteo.com/v1/forecast?latitude="
                        + lieu.getDouble("latitude") + "&longitude=" + lieu.getDouble("longitude")
                        + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,"
                        + "precipitation,weather_code,wind_speed_10m&timezone=Africa%2FPorto-Novo")
                        .getJSONObject("current");
                t = "📍 " + lieu.optString("name")
                        + "\n" + decrire(m.getInt("weather_code"))
                        + "\n🌡 " + m.getDouble("temperature_2m") + " °C (ressentie "
                        + m.getDouble("apparent_temperature") + " °C)"
                        + "\n💧 Humidité : " + m.getInt("relative_humidity_2m") + " %"
                        + "\n🌧 Pluie : " + m.getDouble("precipitation") + " mm"
                        + "\n💨 Vent : " + m.getDouble("wind_speed_10m") + " km/h"
                        + "\nRelevé : " + m.getString("time").replace('T', ' ')
                        + "\nSource : Open-Meteo.com";
                ok = true;
            } catch (Exception e) {
                t = "Erreur : impossible de charger la météo. Touchez Actualiser.";
            }
            final String resultat = t;
            final boolean reussi = ok;
            ecran.post(() -> {
                fin();
                if (numero != demandeMeteo) return;
                meteo.setText(resultat);
                actualiserBtn.setVisibility(View.VISIBLE);
                partagerBtn.setVisibility(reussi ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void debut(String message) {
        enCours++;
        progression.setVisibility(View.VISIBLE);
        meteo.setText(message);
        actualiserBtn.setVisibility(View.GONE);
        partagerBtn.setVisibility(View.GONE);
    }

    private void fin() {
        if (--enCours <= 0) progression.setVisibility(View.INVISIBLE);
    }

    private static JSONObject telecharger(String adresse) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(adresse).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        try (InputStream flux = c.getInputStream();
             Scanner s = new Scanner(flux, "UTF-8").useDelimiter("\\A")) {
            return new JSONObject(s.next());
        } finally {
            c.disconnect();
        }
    }

    private LinearLayout colonne() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView texte(String s, int taille) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(taille);
        t.setTextColor(0xFF1B1B1B);
        t.setPadding(30, 30, 30, 30);
        return t;
    }

    private GradientDrawable fond(int couleur) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(couleur);
        g.setCornerRadius(30);
        return g;
    }

    private Button bouton(String libelle, int couleur, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(libelle);
        b.setAllCaps(false);
        b.setTextColor(couleur == JAUNE ? Color.BLACK : Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), fond(couleur), null));
        b.setOnClickListener(action);
        return b;
    }

    private LinearLayout.LayoutParams marges() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(0, 10, 0, 10);
        return p;
    }

    private static String decrire(int code) {
        if (code == 0) return "☀ Ciel dégagé";
        if (code <= 3) return "⛅ Nuageux";
        if (code <= 48) return "🌫 Brouillard";
        if (code <= 57) return "🌦 Bruine";
        if (code <= 67) return "🌧 Pluie";
        if (code <= 82) return "🌧 Averses";
        return "⛈ Orage";
    }
}
