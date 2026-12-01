package com.techgenius.tvoslauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Mod PL: układ centrum sterowania jak w tvOS 26/27. Wzorem jest zrzut Apple 1920×1080 (Newsroom, czerwiec 2025)
 * i instrukcja tvOS 27: duży kwadratowy kafel „Wyłącz zasilanie” po lewej (wysokość dwóch kapsuł), obok niego Wi-Fi
 * i „Nie przeszkadzać”, niżej „Dźwięk” i „Usypianie”, pod nimi okrągłe przyciski. Zmierzone wymiary tvOS:
 * kapsuła 205×94 px, kafel 205×203 px, koło 93 px, odstępy 17 px, róg kafla ok. 48 px, nazwy w dwóch liniach.
 * Launcher ma więcej elementów (Bluetooth, pamięć, tryb Ambient, pogoda), więc kolejne kapsuły idą w następnych
 * rzędach, a ostatnia bez pary zajmuje całą szerokość.
 * Trzy układy (Scenes.getModPlCcLayout): siatka oryginału, tvOS 27 w wymiarach Apple i tvOS 27 w większych
 * wymiarach oryginału (czytelniejsze polskie nazwy). Funkcje są wołane z łatek w ControlPanelOverlay.
 * Plik źródłowy leży w pl/java/, a pl/naloz.py kopiuje go do src/ przy każdym buildzie.
 */
final class ModPlCentrum {
    private ModPlCentrum() { }

    static final int ORYGINAL = 0, TVOS = 1, TVOS_DUZY = 2;
    /** Nazwy układów w ustawieniach (klucze tłumaczeń), w kolejności wartości. */
    static final String[] NAZWY = {"Original grid", "tvOS 27", "tvOS 27, larger"};

    static int uklad(Context c) {
        return Math.max(0, Math.min(NAZWY.length - 1, Scenes.getModPlCcLayout(c)));
    }

    static String nazwa(Context c) {
        return NAZWY[uklad(c)];
    }

    /** Następny układ po kliknięciu wiersza w ustawieniach. */
    static void nastepny(Context c) {
        Scenes.setModPlCcLayout(c, (uklad(c) + 1) % NAZWY.length);
    }

    private static boolean tv(Context c) {
        return uklad(c) != ORYGINAL;
    }

    /** Wymiar w jednostkach projektu (2 px przy 1080p): oryginału albo, w układzie „tvOS 27”, zmierzony w tvOS. */
    static int wymiar(Context c, float unit, float oryginal, float tvos) {
        return Math.round(unit * (uklad(c) == TVOS ? tvos : oryginal));
    }

    /** Kolejność kapsuł jak w tvOS: Wi-Fi i „Nie przeszkadzać” przy kaflu zasilania, potem dźwięk i usypianie. */
    static int kolejnosc(String znak) {
        if ("wifi".equals(znak)) return 0;
        if ("moon".equals(znak)) return 1;
        if ("audio".equals(znak)) return 2;
        if ("timer".equals(znak)) return 3;
        if ("bluetooth".equals(znak)) return 4;
        if ("memory".equals(znak)) return 5;
        if ("ambient".equals(znak)) return 6;
        return 99;   // zasilanie na końcu listy: pierwsze zaznaczenie po otwarciu nie pada na „Wyłącz zasilanie”
    }

    /**
     * Miejsce kafla w panelu: {x, y, szerokość, wysokość}. {@code nr} to numer kapsuły wśród {@code inne} kapsuł
     * poza zasilaniem. Kafel zasilania zajmuje lewą kolumnę dwóch pierwszych rzędów; ostatnia kapsuła bez pary
     * dostaje całą szerokość.
     */
    static int[] miejsce(boolean zasilanie, boolean jestZasilanie, int nr, int inne, int col, int cap, int gap) {
        if (zasilanie) return new int[]{0, 0, col, 2 * cap + gap};
        int k = nr, rzad, kolumna;
        if (jestZasilanie) {
            if (nr < 2) return new int[]{col + gap, nr * (cap + gap), col, cap};
            k = nr - 2;
            inne -= 2;
            rzad = 2 + k / 2;
        } else {
            rzad = k / 2;
        }
        kolumna = k % 2;
        boolean samotna = kolumna == 0 && k == inne - 1;
        return new int[]{kolumna * (col + gap), rzad * (cap + gap), samotna ? 2 * col + gap : col, cap};
    }

    /** Liczba rzędów kapsuł w układzie tvOS. */
    static int rzedy(boolean jestZasilanie, int inne) {
        if (jestZasilanie) return 2 + (Math.max(0, inne - 2) + 1) / 2;
        return (inne + 1) / 2;
    }

    private static boolean duzy(int w, int h) {
        return h > w * 0.7f;
    }

    /** Zaokrąglenie kafla: koło dla przycisku z samą ikoną, róg jak w tvOS dla dużego kafla, pigułka dla kapsuły. */
    static float promien(Context c, float oryginal, int w, int h, boolean samaIkona) {
        if (!tv(c)) return oryginal;
        if (samaIkona) return Math.min(w, h) / 2f;
        return duzy(w, h) ? w * 0.235f : h / 2f;
    }

    /** Róg szerokiego kafla pogody: taki jak dużego kafla zasilania. */
    static float promienPogody(Context c, float oryginal, float unit, int h) {
        if (!tv(c)) return oryginal;
        return Math.min(h / 2f, wymiar(c, unit, 141f, 102.5f) * 0.235f);
    }

    /** Rozmiar ikony w kaflu. */
    static int ikona(Context c, int oryginal, int w, int h, float unit, boolean samaIkona) {
        if (!tv(c)) return oryginal;
        if (samaIkona) return Math.round(Math.min(w, h) * 0.42f);
        if (duzy(w, h)) return Math.round(Math.min(w, h) * 0.44f);
        return uklad(c) == TVOS ? Math.round(unit * 22f) : oryginal;
    }

    /** W tvOS ikony zasilania i wygaszacza są białe (kolor mają tylko Wi-Fi i Bluetooth). */
    static int kolorIkony(Context c, String znak, int oryginal, int neutralny) {
        if (tv(c) && ("power".equals(znak) || "ambient".equals(znak))) return neutralny;
        return oryginal;
    }

    // ------------------------------------------------------------------ kapsuła „Pamięć” (od 2.3.0)
    // Wybór użytkownika z 1.12.2026 (kanwa, wariant „C z kolorem”): nasz układ kapsuły, a zajętość pokazuje pierścień
    // wokół pomniejszonej ikony kości, jak w widżecie Baterie w iOS. Łuk w zielonym systemowym Apple (tryb ciemny).

    /** Zielony systemowy Apple w trybie ciemnym. */
    static final int ZIELONY = 0xFF30D158;

    /** Średnica pierścienia pamięci (px): w układach tvOS obejmuje ikonę kości pomniejszoną do ok. 70%. */
    static int pierscien(Context c, float unit, int oryginal) {
        if (!tv(c)) return oryginal;
        return Math.round(unit * (uklad(c) == TVOS ? 28f : 34f));
    }

    /** Grubość kreski pierścienia (px): w układach tvOS cieńsza, bo w środku jest ikona, a nie liczba. */
    static float gruboscPierscienia(Context c, float unit, float oryginal) {
        return tv(c) ? Math.max(2f, unit * 2.4f) : oryginal;
    }

    /** Tor pierścienia: biel 25% na szkle, czerń 12% na białej kapsule zaznaczenia. */
    static int torPierscienia(Context c, boolean jasneTlo, int oryginal) {
        if (!tv(c)) return oryginal;
        return jasneTlo ? 0x1F000000 : 0x40FFFFFF;
    }

    /** Łuk zajętości: w układach tvOS zawsze zielony Apple (oryginał zmienia kolor z zajętością). */
    static int lukPierscienia(Context c, int oryginal) {
        return tv(c) ? ZIELONY : oryginal;
    }

    /**
     * W układach tvOS środek pierścienia zajmuje ikona kości pamięci (biała na szkle, ciemna na białej kapsule).
     * Zwraca true, gdy środek jest już narysowany i oryginał ma nie rysować liczby procentów.
     */
    static boolean ikonaWPierscieniu(View pierscien, Canvas plotno, boolean jasneTlo) {
        if (!tv(pierscien.getContext())) return false;
        int w = pierscien.getWidth(), h = pierscien.getHeight();
        int bok = Math.round(Math.min(w, h) * 0.52f);
        if (bok <= 0) return true;
        Bitmap ikona = Glyphs.get("memory", bok, jasneTlo ? 0xFF111114 : 0xFFFFFFFF);
        if (ikona != null && !ikona.isRecycled()) {
            plotno.drawBitmap(ikona, (w - bok) / 2f, (h - bok) / 2f, null);
        }
        return true;
    }

    /**
     * Napis w jednej linii (np. „0° · Warszawa” w kafelku pogody): w układach tvOS 27 czcionka maleje, aż całość się
     * zmieści (najwyżej do 72% wielkości), a dopiero potem napis jest ucinany. Dopasowanie powtarza się po każdej
     * zmianie tekstu i szerokości.
     */
    static void zmiescWLinii(final TextView napis) {
        if (!tv(napis.getContext())) return;
        final float bazowy = napis.getTextSize();
        final Runnable dopasuj = new Runnable() {
            @Override
            public void run() {
                int dostepne = napis.getWidth() - napis.getPaddingLeft() - napis.getPaddingRight();
                CharSequence tekst = napis.getText();
                if (dostepne <= 0 || tekst == null || tekst.length() == 0) return;
                android.graphics.Paint pedzel = new android.graphics.Paint(napis.getPaint());
                pedzel.setTextSize(bazowy);
                float szer = pedzel.measureText(tekst.toString());
                float nowy = szer > dostepne ? Math.max(bazowy * 0.72f, bazowy * dostepne / szer * 0.98f) : bazowy;
                if (Math.abs(nowy - napis.getTextSize()) > 0.5f) napis.setTextSize(TypedValue.COMPLEX_UNIT_PX, nowy);
            }
        };
        napis.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol) v.post(dopasuj);
            }
        });
        napis.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int d) { }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int d) { }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                napis.post(dopasuj);
            }
        });
        napis.post(dopasuj);
    }

    /**
     * Stan pod nazwą po czyszczeniu pamięci. Pełne zdanie oryginału („Zwolniono 123 MB”, „Pamięć zoptymalizowana”)
     * nie mieści się w kapsule układów tvOS, więc kapsuła pokazuje krótką wersję, a pełne zdanie zostaje w dymku.
     */
    static String stanPoCzyszczeniu(Context c, long zwolnioneMb, String pelny) {
        if (!tv(c)) return pelny;
        return zwolnioneMb > 0L ? "−" + zwolnioneMb + " MB" : I18n.t(c, "Done");
    }

    /**
     * Kapsuła pamięci w układach tvOS: te same odstępy i czcionki co pozostałe kapsuły, a środek pierścienia
     * wypada tam, gdzie środki ikon sąsiednich kapsuł (pierścień jest większy od ikony, więc wychodzi poza jej pole).
     */
    static void dopasujPamiec(Context c, LinearLayout kafel, View pierscien, TextView nazwa, TextView stan,
                              int w, int h, float unit, int srednica) {
        if (!tv(c) || nazwa == null) {
            dopasuj(c, kafel, pierscien, nazwa, stan, w, h, unit, srednica);
            return;
        }
        Ui.textSize(nazwa, 12.5f);
        if (stan != null) Ui.textSize(stan, 10.5f);
        int ikona = ikona(c, Math.round(unit * 25f), w, h, unit, false);
        dopasuj(c, kafel, pierscien, nazwa, stan, w, h, unit, ikona);
        if (duzy(w, h)) return;
        boolean ciasny = uklad(c) == TVOS;
        int nadmiar = Math.max(0, srednica - ikona);
        int lewy = Math.round(unit * (ciasny ? 10f : 14f)) - nadmiar / 2;
        int odIkony = Math.round(unit * (ciasny ? 7f : 10f)) - (nadmiar - nadmiar / 2);
        kafel.setPadding(Math.max(0, lewy), 0, kafel.getPaddingRight(), 0);
        View teksty = (View) nazwa.getParent();
        ViewGroup.LayoutParams lp = teksty.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).leftMargin = Math.max(0, odIkony);
            teksty.setLayoutParams(lp);
        }
    }

    /** Górny margines panelu: gdy wyższy panel nie mieści się pod domyślnym marginesem, przesuwa go w górę. */
    static int gora(int domyslna, int wysokoscPanelu, int wysokoscEkranu, float unit) {
        int zapas = Math.round(unit * 12f);
        if (wysokoscPanelu <= 0 || domyslna + wysokoscPanelu + zapas <= wysokoscEkranu) return domyslna;
        return Math.max(Math.round(unit * 8f), wysokoscEkranu - wysokoscPanelu - zapas);
    }

    /**
     * Ostatnie poprawki zbudowanego kafla (wołane z makeTile): nazwa w dwóch liniach zamiast ucinania, mniejsza
     * czcionka, gdy najdłuższe słowo się nie mieści, a duży kafel zasilania z ikoną nad nazwą.
     */
    static void dopasuj(Context c, LinearLayout kafel, View ikona, TextView nazwa, TextView stan, int w, int h,
                        float unit, int rozmiarIkony) {
        if (Build.VERSION.SDK_INT >= 26) kafel.setDefaultFocusHighlightEnabled(false);
        if (!tv(c) || nazwa == null) return;
        boolean ciasny = uklad(c) == TVOS;
        boolean duzy = duzy(w, h);
        View teksty = (View) nazwa.getParent();
        int dostepne;
        if (duzy) {
            int odstep = Math.round(unit * (ciasny ? 6f : 9f));
            kafel.setOrientation(LinearLayout.VERTICAL);
            kafel.setGravity(Gravity.CENTER);
            kafel.setPadding(odstep, odstep, odstep, odstep);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Math.round(unit * (ciasny ? 4f : 6f));
            teksty.setLayoutParams(lp);
            if (teksty instanceof LinearLayout) ((LinearLayout) teksty).setGravity(Gravity.CENTER_HORIZONTAL);
            nazwa.setGravity(Gravity.CENTER);
            if (stan != null) stan.setGravity(Gravity.CENTER);
            dostepne = w - 2 * odstep;
        } else {
            int lewy = Math.round(unit * (ciasny ? 10f : 14f)), prawy = Math.round(unit * (ciasny ? 7f : 12f));
            int odIkony = Math.round(unit * (ciasny ? 7f : 10f));
            kafel.setPadding(lewy, 0, prawy, 0);
            ViewGroup.LayoutParams lp = teksty.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).leftMargin = odIkony;
                teksty.setLayoutParams(lp);
            }
            dostepne = w - lewy - prawy - rozmiarIkony - odIkony;
        }
        nazwa.setSingleLine(false);
        nazwa.setMaxLines(2);
        nazwa.setEllipsize(TextUtils.TruncateAt.END);
        nazwa.setLineSpacing(0f, 0.94f);
        CharSequence tekst = nazwa.getText();
        if (tekst == null || dostepne <= 0) return;
        float najdluzsze = 0f;
        for (String slowo : tekst.toString().split("\\s+")) {
            najdluzsze = Math.max(najdluzsze, nazwa.getPaint().measureText(slowo));
        }
        if (najdluzsze > dostepne) {
            // w wymiarach Apple polskie słowa są za długie (np. „przeszkadzać”), więc tam czcionka może zmaleć bardziej
            float skala = Math.max(ciasny ? 0.62f : 0.74f, dostepne / najdluzsze * 0.97f);
            nazwa.setTextSize(TypedValue.COMPLEX_UNIT_PX, nazwa.getTextSize() * skala);
        }
        if (ciasny && stan != null) {
            // kapsuła 94 px mieści dwie linie: przy nazwie w dwóch liniach stan znika, jak w tvOS („Do Not Disturb”)
            final TextView n = nazwa, s = stan;
            nazwa.post(new Runnable() {
                @Override
                public void run() {
                    if (n.getLineCount() > 1) s.setVisibility(View.GONE);
                }
            });
        }
    }
}
