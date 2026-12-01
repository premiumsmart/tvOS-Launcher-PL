# Nakłada polskie teksty moda na zasoby launchera (res/values-pl/strings.xml).
#
# Od wersji 2.3.0 oryginał trzyma teksty w zasobach Androida (res/values*/strings.xml), a nie w kodzie.
# Polski plik autora zostaje jako podkład, a ten skrypt nadpisuje w nim wartości. Kolejność ważności:
#   1. pl_zasoby.txt        nazwa_zasobu|polski tekst   (nadpisanie po NAZWIE zasobu; też <plurals>: nazwa#few|tekst)
#   2. en.txt + pl_N.txt, pl_dodatkowe.txt, pl_dynamiczne.txt  (nasze tłumaczenia po angielskim brzmieniu)
#   3. tłumaczenie autora   (zostaje bez zmian)
# Teksty w plikach .txt mają \n jako nową linię (jak literał Javy). Znaczniki formatu: w pl_zasoby.txt takie
# same jak w angielskim zasobie (%1$s), w starych plikach %s albo dziury {1}.
#
# Zmiana brzmienia ANGIELSKIEGO (tekst, który w modzie znaczy co innego niż u autora, np. „Reddit Wallpapers” ->
# „Wallpapers from the internet”):  en:nazwa_zasobu|nowy angielski tekst  w pl_zasoby.txt. Skrypt wpisuje go do
# res/values/strings.xml, a z pozostałych języków (poza polskim) usuwa ten zasób, żeby pokazywały nowy angielski
# zamiast nieprawdziwego starego tłumaczenia. Polski tekst szukany jest wtedy po NOWYM angielskim brzmieniu
# i musi istnieć (u nas albo w pl_zasoby.txt), inaczej skrypt kończy się błędem.
#
# Ujednolicenie słownictwa w tekstach AUTORA (tych, których nie nadpisujemy):  zamien:stary|nowy  w pl_zasoby.txt,
# np. zamien:ADB WiFi|ADB Wi-Fi. Zamiany idą po kolei, tylko w polskich tekstach wziętych od autora.
#
# Uruchomienie:  python -I pl/zasoby.py            (nadpisuje res/values-pl/strings.xml; przy wpisach en: także
#                                                   res/values/strings.xml i pozostałe języki)
#                python -I pl/zasoby.py --raport   (nic nie zapisuje; wypisuje, skąd bierze się każdy tekst,
#                                                   do build/zasoby-raport.tsv)
import glob
import io
import os
import re
import sys
from xml.sax.saxutils import escape as xml_escape, unescape as xml_unescape

sys.stdout.reconfigure(encoding="utf-8")

TU = os.path.dirname(os.path.abspath(__file__))
RES = os.path.normpath(os.path.join(TU, "..", "res"))
PLIK_EN = os.path.join(RES, "values", "strings.xml")
PLIK_PL = os.path.join(RES, "values-pl", "strings.xml")
TYLKO_RAPORT = "--raport" in sys.argv

WPIS = re.compile(r'(<string name="([^"]+)"[^>]*>)(.*?)(</string>)', re.S)
MNOGIE = re.compile(r'(<plurals name="([^"]+)"[^>]*>)(.*?)(</plurals>)', re.S)
POZYCJA = re.compile(r'(<item quantity="([^"]+)">)(.*?)(</item>)', re.S)
# w zasobach launchera występują tylko %s, %N$s i %N$d; goły znak % (np. „50%”) jest zwykłym tekstem
FORMAT = re.compile(r'%(?:(\d+)\$)?([sd])|%%')
DZIURA = re.compile(r'\{(\d)\}')
UCIECZKA = re.compile(r'\\(u[0-9a-fA-F]{4}|.)', re.S)

bledy = []


def z_xml(surowe):
    """Wartość z pliku strings.xml -> prawdziwy tekst."""
    t = xml_unescape(surowe, {"&quot;": '"', "&apos;": "'"}).strip()
    if len(t) >= 2 and t[0] == '"' and t[-1] == '"' and not t.endswith('\\"'):
        t = t[1:-1]

    def zamien(m):
        z = m.group(1)
        if z[0] == "u" and len(z) == 5:
            return chr(int(z[1:], 16))
        return {"n": "\n", "t": "\t"}.get(z, z)
    return UCIECZKA.sub(zamien, t)


def do_xml(tekst):
    """Prawdziwy tekst -> wartość do strings.xml (zawsze w cudzysłowach, jak u autora)."""
    t = tekst.replace("\\", "\\\\").replace('"', '\\"').replace("'", "\\'").replace("\n", "\\n").replace("\t", "\\t")
    if t[:1] in ("@", "?"):
        t = "\\" + t
    return '"' + xml_escape(t) + '"'


def z_javy(literal):
    """Tekst z plików .txt (konwencja literału Javy) -> prawdziwy tekst."""
    def zamien(m):
        z = m.group(1)
        if z[0] == "u" and len(z) == 5:
            return chr(int(z[1:], 16))
        return {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "f": "\f", "0": "\0"}.get(z, z)
    return UCIECZKA.sub(zamien, literal)


def klucz(tekst):
    """Sprowadza znaczniki formatu (%s, %1$d) do dziur {n} i %% do %, żeby porównywać teksty między wersjami.
    Zwraca (tekst z dziurami, lista znaczników w kolejności dziur)."""
    znaczniki = {}
    kolejny = [0]

    def zamien(m):
        if m.group(0) == "%%":
            return "%"
        if m.group(1):
            n = int(m.group(1))
        else:
            kolejny[0] += 1
            n = kolejny[0]
        znaczniki[n] = m.group(0)
        return "{%d}" % n
    return FORMAT.sub(zamien, tekst), znaczniki


def z_dziur(tekst_pl, znaczniki_en):
    """Tekst polski z dziurami {n} -> znaczniki zapisane dokładnie tak jak w angielskim zasobie."""
    def zamien(m):
        n = int(m.group(1))
        return znaczniki_en.get(n, m.group(0))
    return DZIURA.sub(zamien, tekst_pl)


def czytaj_numerowane(sciezka):
    wynik = {}
    for linia in io.open(sciezka, encoding="utf-8").read().split("\n"):
        if not linia.strip() or linia.startswith("#") or "|" not in linia:
            continue
        nr, tekst = linia.split("|", 1)
        wynik[nr] = tekst
    return wynik


def czytaj_pary(sciezka):
    pary, en = [], None
    if not os.path.exists(sciezka):
        return pary
    for linia in io.open(sciezka, encoding="utf-8").read().split("\n"):
        if linia.startswith("E|"):
            en = linia[2:]
        elif linia.startswith("P|") and en is not None:
            pary.append((en, linia[2:]))
            en = None
    return pary


def nasze_tlumaczenia():
    """Mapa: klucz angielski (z dziurami) -> polski tekst (z dziurami)."""
    mapa = {}
    en = czytaj_numerowane(os.path.join(TU, "en.txt"))
    pl = {}
    for plik in sorted(glob.glob(os.path.join(TU, "pl_[0-9]*.txt"))):
        pl.update(czytaj_numerowane(plik))
    pary = [(en[nr], pl[nr]) for nr in sorted(en) if nr in pl]
    pary += czytaj_pary(os.path.join(TU, "pl_dodatkowe.txt"))
    pary += czytaj_pary(os.path.join(TU, "pl_dynamiczne.txt"))
    for e, p in pary:
        ke, _ = klucz(z_javy(e))
        kp, _ = klucz(z_javy(p))
        mapa.setdefault(ke, kp)
    return mapa


def nadpisania_po_nazwie():
    """Zwraca (polskie nadpisania po nazwie, angielskie nadpisania z wierszy „en:nazwa|tekst”,
    zamiany słów w tekstach autora z wierszy „zamien:stary|nowy”)."""
    wynik, angielskie, zamiany = {}, {}, []
    sciezka = os.path.join(TU, "pl_zasoby.txt")
    if not os.path.exists(sciezka):
        return wynik, angielskie, zamiany
    for nr, linia in enumerate(io.open(sciezka, encoding="utf-8").read().split("\n"), 1):
        if not linia.strip() or linia.startswith("#"):
            continue
        if "|" not in linia:
            bledy.append("pl_zasoby.txt:%d brak znaku | w linii" % nr)
            continue
        nazwa, tekst = linia.split("|", 1)
        if nazwa.startswith("zamien:"):
            zamiany.append((z_javy(nazwa[7:]), z_javy(tekst)))
            continue
        cel = wynik
        if nazwa.startswith("en:"):
            nazwa, cel = nazwa[3:], angielskie
        if nazwa in cel:
            bledy.append("pl_zasoby.txt:%d powtórzona nazwa %s" % (nr, nazwa))
        cel[nazwa] = z_javy(tekst)
    return wynik, angielskie, zamiany


def inne_jezyki():
    """Pliki strings.xml pozostałych języków (bez angielskiego i polskiego)."""
    wynik = []
    for kat in sorted(glob.glob(os.path.join(RES, "values-*"))):
        plik = os.path.join(kat, "strings.xml")
        if os.path.isfile(plik) and os.path.normpath(plik) != os.path.normpath(PLIK_PL):
            wynik.append(plik)
    return wynik


def formaty(tekst):
    return sorted(m.group(0) for m in FORMAT.finditer(tekst) if m.group(0) != "%%")


def main():
    tresc_en = io.open(PLIK_EN, encoding="utf-8").read()
    tresc_pl = io.open(PLIK_PL, encoding="utf-8").read()
    en = {m.group(2): z_xml(m.group(3)) for m in WPIS.finditer(tresc_en)}
    en_mnogie = {m.group(2) for m in MNOGIE.finditer(tresc_en)}
    mapa = nasze_tlumaczenia()
    mapa_bez_odstepow = {}
    for k, v in mapa.items():
        mapa_bez_odstepow.setdefault(k.strip(), v.strip())
    po_nazwie, en_nowe, zamiany = nadpisania_po_nazwie()

    # zmiany brzmienia angielskiego: sprawdzenie i podmiana w słowniku, po którym szukamy polskich tekstów
    for nazwa, nowy in en_nowe.items():
        if nazwa not in en:
            bledy.append("pl_zasoby.txt: en:%s - nie ma takiego zasobu" % nazwa)
        elif formaty(en[nazwa]) != formaty(nowy):
            bledy.append("pl_zasoby.txt: en:%s ma inne znaczniki formatu niż oryginał (%s / %s)"
                         % (nazwa, formaty(en[nazwa]), formaty(nowy)))
        else:
            en[nazwa] = nowy

    def podmien_en(m):
        if m.group(2) in en_nowe and m.group(2) in en:
            return m.group(1) + do_xml(en_nowe[m.group(2)]) + m.group(4)
        return m.group(0)
    nowa_tresc_en = WPIS.sub(podmien_en, tresc_en)
    uzyte_nazwy = set()
    raport = []
    licznik = {"nazwa": 0, "nasze": 0, "autor": 0, "bez zmian": 0}

    def brzegi(e, nowy):
        """Nasze pliki .txt nie mają spacji na brzegach, a kod skleja takie teksty z dalszą częścią
        („Looks like ” + miasto). Odstęp z brzegu angielskiego tekstu wraca więc do polskiego."""
        lewy, prawy = e[:len(e) - len(e.lstrip())], e[len(e.rstrip()):]
        if lewy and nowy and not nowy[0].isspace():
            nowy = lewy + nowy
        if prawy and nowy and not nowy[-1].isspace():
            nowy = nowy + prawy
        return nowy

    def od_autora(stare_pl):
        t = stare_pl
        for a, b in zamiany:
            t = t.replace(a, b)
        return t, "autor"

    def nowa_wartosc(nazwa, stare_pl):
        """Zwraca (polski tekst, źródło)."""
        e = en.get(nazwa)
        if nazwa in po_nazwie:
            uzyte_nazwy.add(nazwa)
            nowy = po_nazwie[nazwa]
            if e is not None:
                nowy = brzegi(e, nowy)
            if e is not None and formaty(e) != formaty(nowy):
                bledy.append("pl_zasoby.txt: %s ma inne znaczniki formatu niż angielski (%s / %s)"
                             % (nazwa, formaty(e), formaty(nowy)))
            return nowy, "nazwa"
        if e is None:
            return od_autora(stare_pl)
        ke, znaczniki = klucz(e)
        p = mapa.get(ke)
        if p is None and ke.strip() in mapa_bez_odstepow and ke.strip():
            srodek = mapa_bez_odstepow[ke.strip()]
            p = ke[:len(ke) - len(ke.lstrip())] + srodek + ke[len(ke.rstrip()):]
        if p is None:
            return od_autora(stare_pl)
        nowy = brzegi(e, z_dziur(p, znaczniki))
        if formaty(e) != formaty(nowy) or DZIURA.search(nowy):
            bledy.append("%s: nasze tłumaczenie ma inne znaczniki formatu (%s / %s): %r"
                         % (nazwa, formaty(e), formaty(nowy), nowy))
            return od_autora(stare_pl)
        return nowy, "nasze"

    def podmien(m):
        nazwa, stare = m.group(2), z_xml(m.group(3))
        nowy, zrodlo = nowa_wartosc(nazwa, stare)
        if nazwa in en_nowe and zrodlo == "autor":
            bledy.append("pl_zasoby.txt: en:%s zmienia angielski tekst, ale nie ma do niego polskiego "
                         "(dopisz „%s|…” albo tłumaczenie w pl_dodatkowe.txt)" % (nazwa, nazwa))
        if nowy == stare and zrodlo != "autor":
            licznik["bez zmian"] += 1
        licznik[zrodlo] += 1
        raport.append((zrodlo, nazwa, en.get(nazwa, ""), stare, nowy))
        if nowy == stare:
            return m.group(0)
        return m.group(1) + do_xml(nowy) + m.group(4)

    def podmien_mnogie(m):
        nazwa = m.group(2)

        def pozycja(p):
            pelna = "%s#%s" % (nazwa, p.group(2))
            if pelna in po_nazwie:
                uzyte_nazwy.add(pelna)
                raport.append(("nazwa", pelna, "", z_xml(p.group(3)), po_nazwie[pelna]))
                return p.group(1) + do_xml(po_nazwie[pelna]) + p.group(4)
            return p.group(0)
        return m.group(1) + POZYCJA.sub(pozycja, m.group(3)) + m.group(4)

    nowa_tresc = WPIS.sub(podmien, tresc_pl)
    nowa_tresc = MNOGIE.sub(podmien_mnogie, nowa_tresc)

    for nazwa in po_nazwie:
        if nazwa not in uzyte_nazwy:
            baza = nazwa.split("#", 1)[0]
            if baza not in en and baza not in en_mnogie:
                bledy.append("pl_zasoby.txt: nie ma zasobu o nazwie %s" % nazwa)
            else:
                bledy.append("pl_zasoby.txt: zasób %s nie występuje w polskim pliku autora" % nazwa)
    brak_w_pl = [n for n in en if not re.search(r'<string name="%s"' % re.escape(n), tresc_pl)]
    if brak_w_pl:
        bledy.append("w polskim pliku autora brakuje %d zasobów, np. %s" % (len(brak_w_pl), brak_w_pl[:5]))

    if bledy:
        print("BŁĘDY (%d):" % len(bledy))
        for b in bledy:
            print("  " + b)
        sys.exit(1)

    print("Zasoby polskie: %d tekstów; z pl_zasoby.txt (po nazwie): %d, z naszych tłumaczeń: %d, od autora: %d"
          % (len(raport), licznik["nazwa"], licznik["nasze"], licznik["autor"]))
    if TYLKO_RAPORT:
        wyj = os.path.normpath(os.path.join(TU, "..", "build", "zasoby-raport.tsv"))
        os.makedirs(os.path.dirname(wyj), exist_ok=True)
        with io.open(wyj, "w", encoding="utf-8", newline="\n") as f:
            f.write("źródło\tnazwa\tangielski\tpolski autora\tpolski w modzie\n")
            for w in raport:
                f.write("\t".join(x.replace("\n", "\\n").replace("\t", " ") for x in w) + "\n")
        print("Raport: " + wyj)
        return
    with io.open(PLIK_PL, "w", encoding="utf-8", newline="\n") as f:
        f.write(nowa_tresc)
    print("Zapisano: " + PLIK_PL)
    if en_nowe:
        with io.open(PLIK_EN, "w", encoding="utf-8", newline="\n") as f:
            f.write(nowa_tresc_en)
        usuniete = 0
        for plik in inne_jezyki():
            tresc = io.open(plik, encoding="utf-8").read()
            nowa, ile = re.subn(r'[ \t]*<string name="(%s)"[^>]*>.*?</string>[ \t]*\r?\n'
                                % "|".join(re.escape(n) for n in en_nowe), "", tresc, flags=re.S)
            if ile:
                usuniete += ile
                with io.open(plik, "w", encoding="utf-8", newline="\n") as f:
                    f.write(nowa)
        print("Zmienione teksty angielskie: %d (usunięte stare tłumaczenia w innych językach: %d)"
              % (len(en_nowe), usuniete))


if __name__ == "__main__":
    main()
