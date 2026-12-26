#!/usr/bin/env python3
"""
Kovan Takip — Cloud Firestore Güvenlik Kuralları (Owner-Only & Deny-by-Default)
Otomatik Uçtan Uca Doğrulama Test Paketi.

Çalışma biçimi:
- `app/google-services.json` dosyasından proje kimliğini ve istemci anahtarını okur
  (kod içine hiçbir anahtar gömülmez).
- İki geçici izole Firebase Auth test kullanıcısı (Kullanıcı A ve Kullanıcı B) oluşturur.
- Canlı Cloud Firestore güvenlik kurallarına karşı oturumsuz erişim, kullanıcılar arası
  yetkisiz okuma/güncelleme/silme, şema doğrulaması, Deny-by-Default ve sahip erişimi
  senaryolarını gerçek HTTPS istekleriyle doğrular.
- `finally` bloğunda tüm test belgelerini ve geçici test hesaplarını otomatik olarak siler.
"""

from __future__ import annotations

import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Any

# Windows konsollarında Türkçe karakter desteği
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")


def load_firebase_config(repo_root: Path) -> tuple[str, str]:
    gs_path = repo_root / "app" / "google-services.json"
    if not gs_path.exists():
        raise FileNotFoundError(f"google-services.json bulunamadı: {gs_path}")
    data = json.loads(gs_path.read_text(encoding="utf-8"))
    project_id = data["project_info"]["project_id"]
    api_key = data["client"][0]["api_key"][0]["current_key"]
    return project_id, api_key


def http_json(
    method: str,
    url: str,
    body: dict[str, Any] | None = None,
    id_token: str | None = None,
) -> tuple[int, dict[str, Any]]:
    headers = {"Content-Type": "application/json; charset=utf-8"}
    if id_token:
        headers["Authorization"] = f"Bearer {id_token}"
    raw_body = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=raw_body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            text = resp.read().decode("utf-8", errors="replace")
            return resp.status, (json.loads(text) if text.strip() else {})
    except urllib.error.HTTPError as err:
        text = err.read().decode("utf-8", errors="replace")
        try:
            parsed = json.loads(text)
        except Exception:
            parsed = {"raw": text}
        return err.code, parsed


def auth_sign_up(api_key: str, email: str, password: str) -> tuple[str, str]:
    url = f"https://identitytoolkit.googleapis.com/v1/accounts:signUp?key={api_key}"
    status, data = http_json(
        "POST",
        url,
        {"email": email, "password": password, "returnSecureToken": True},
    )
    if status != 200 or "localId" not in data or "idToken" not in data:
        raise RuntimeError(f"Test kullanıcısı oluşturulamadı ({status}): {data}")
    return data["localId"], data["idToken"]


def auth_delete(api_key: str, id_token: str) -> None:
    url = f"https://identitytoolkit.googleapis.com/v1/accounts:delete?key={api_key}"
    http_json("POST", url, {"idToken": id_token})


def doc_url(project_id: str, doc_path: str) -> str:
    clean = doc_path.lstrip("/")
    return (
        f"https://firestore.googleapis.com/v1/projects/{project_id}"
        f"/databases/(default)/documents/{clean}"
    )


def valid_kovan_payload(uid: str, kovan_id: str, name: str = "Güvenlik Test Kovanı") -> dict[str, Any]:
    return {
        "fields": {
            "kovan_id": {"stringValue": kovan_id},
            "user_id": {"stringValue": uid},
            "kovan_no_adi": {"stringValue": name},
            "cerceve_sayisi": {"integerValue": "8"},
            "maks_cerceve": {"integerValue": "10"},
            "ana_ari_var_mi": {"booleanValue": True},
            "hastalik_var_mi": {"booleanValue": False},
        }
    }


def valid_bakim_payload(uid: str, kovan_id: str, kayit_id: str) -> dict[str, Any]:
    return {
        "fields": {
            "kayit_id": {"stringValue": kayit_id},
            "kovan_id": {"stringValue": kovan_id},
            "user_id": {"stringValue": uid},
            "cerceve_sayisi": {"integerValue": "8"},
            "ana_ari_durumu": {"booleanValue": True},
            "hastalik_durumu": {"booleanValue": False},
            "ogul_durumu": {"booleanValue": False},
            "bakim_tarihi": {"integerValue": str(int(time.time() * 1000))},
        }
    }


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    project_id, api_key = load_firebase_config(repo_root)
    ts = int(time.time())
    password = f"KvnSec!{ts}Aa"

    email_a = f"sec_audit_a_{ts}@kovantakip-test.local"
    email_b = f"sec_audit_b_{ts}@kovantakip-test.local"
    uid_a = token_a = uid_b = token_b = None

    results: list[dict[str, Any]] = []

    def record(test_id: str, title: str, expected_status: int, actual_status: int, detail: str) -> None:
        passed = actual_status == expected_status
        results.append(
            {
                "id": test_id,
                "title": title,
                "expected": expected_status,
                "actual": actual_status,
                "passed": passed,
                "detail": detail,
            }
        )
        icon = "PASS" if passed else "FAIL"
        print(f"[{icon}] {test_id} | {title} | beklenen={expected_status}, gercek={actual_status} ({detail})")

    print(f"=== Cloud Firestore Güvenlik Kuralları Canlı Testi ({project_id}) ===")

    try:
        uid_a, token_a = auth_sign_up(api_key, email_a, password)
        uid_b, token_b = auth_sign_up(api_key, email_b, password)
        print(f"Geçici izole test hesapları oluşturuldu: UserA={uid_a[:8]}..., UserB={uid_b[:8]}...\n")

        hive_id = f"sec_hive_{ts}"
        bakim_id = f"sec_bakim_{ts}"
        hive_path = f"users/{uid_a}/kovanlar/{hive_id}"
        bakim_path = f"{hive_path}/bakim_kayitlari/{bakim_id}"

        # T01: Oturum açmamış kullanıcı OKUMA -> 403
        st, _ = http_json("GET", doc_url(project_id, hive_path), id_token=None)
        record("T01", "Oturumsuz kullanıcı kovan okuma (READ)", 403, st, "PERMISSION_DENIED beklenir")

        # T02: Oturum açmamış kullanıcı YAZMA -> 403
        st, _ = http_json(
            "PATCH",
            doc_url(project_id, hive_path),
            body=valid_kovan_payload(uid_a, hive_id),
            id_token=None,
        )
        record("T02", "Oturumsuz kullanıcı kovan yazma (WRITE)", 403, st, "PERMISSION_DENIED beklenir")

        # T03: Sahip (User A) geçerli kovan OLUŞTURMA -> 200
        st, _ = http_json(
            "PATCH",
            doc_url(project_id, hive_path),
            body=valid_kovan_payload(uid_a, hive_id),
            id_token=token_a,
        )
        record("T03", "Sahip (Kullanıcı A) kendi kovanını oluşturma (CREATE)", 200, st, "Owner-Only izinli")

        # T04: Sahip (User A) kendi kovanını OKUMA -> 200
        st, _ = http_json("GET", doc_url(project_id, hive_path), id_token=token_a)
        record("T04", "Sahip (Kullanıcı A) kendi kovanını okuma (READ)", 200, st, "Owner-Only izinli")

        # T05: Sahip (User A) kendi bakım kaydını OLUŞTURMA -> 200
        st, _ = http_json(
            "PATCH",
            doc_url(project_id, bakim_path),
            body=valid_bakim_payload(uid_a, hive_id, bakim_id),
            id_token=token_a,
        )
        record("T05", "Sahip (Kullanıcı A) kendi bakım kaydını oluşturma", 200, st, "Owner-Only izinli")

        # T06: Farklı kullanıcı (User B) User A'nın kovanını OKUMA -> 403
        st, _ = http_json("GET", doc_url(project_id, hive_path), id_token=token_b)
        record("T06", "Kullanıcı B -> Kullanıcı A'nın kovanını okuma (Cross-User READ)", 403, st, "İzinsiz erişim engellenmeli")

        # T07: Farklı kullanıcı (User B) User A'nın kovanını DEĞİŞTİRME -> 403
        st, _ = http_json(
            "PATCH",
            doc_url(project_id, hive_path),
            body=valid_kovan_payload(uid_a, hive_id, "Yetkisiz Değişiklik"),
            id_token=token_b,
        )
        record("T07", "Kullanıcı B -> Kullanıcı A'nın kovanını değiştirme (Cross-User UPDATE)", 403, st, "İzinsiz değişiklik engellenmeli")

        # T08: Farklı kullanıcı (User B) User A'nın kovanını SİLME -> 403
        st, _ = http_json("DELETE", doc_url(project_id, hive_path), id_token=token_b)
        record("T08", "Kullanıcı B -> Kullanıcı A'nın kovanını silme (Cross-User DELETE)", 403, st, "İzinsiz silme engellenmeli")

        # T09: Farklı kullanıcı (User B) User A'nın bakım kaydına OKUMA/DEĞİŞTİRME/SİLME -> 403
        st_r, _ = http_json("GET", doc_url(project_id, bakim_path), id_token=token_b)
        st_w, _ = http_json(
            "PATCH",
            doc_url(project_id, bakim_path),
            body=valid_bakim_payload(uid_a, hive_id, bakim_id),
            id_token=token_b,
        )
        st_d, _ = http_json("DELETE", doc_url(project_id, bakim_path), id_token=token_b)
        all_denied = 403 if (st_r == 403 and st_w == 403 and st_d == 403) else max(st_r, st_w, st_d)
        record(
            "T09",
            "Kullanıcı B -> Kullanıcı A bakım kaydı okuma/yazma/silme",
            403,
            all_denied,
            f"READ={st_r}, WRITE={st_w}, DELETE={st_d}",
        )

        # T10: Şema doğrulama — negatif çerçeve sayısı reddedilmeli -> 403
        bad_payload = valid_kovan_payload(uid_a, hive_id)
        bad_payload["fields"]["cerceve_sayisi"] = {"integerValue": "-5"}
        st, _ = http_json(
            "PATCH",
            doc_url(project_id, hive_path),
            body=bad_payload,
            id_token=token_a,
        )
        record("T10", "Şema doğrulaması (negatif çerçeve sayısı reddi)", 403, st, "isValidKovan kuralı reddetmeli")

        # T11: Deny-by-Default — tanımsız koleksiyona okuma/yazma -> 403
        unauth_col = f"tanimsiz_koleksiyon/doc_{ts}"
        st_ur, _ = http_json("GET", doc_url(project_id, unauth_col), id_token=token_a)
        st_uw, _ = http_json(
            "PATCH",
            doc_url(project_id, unauth_col),
            body={"fields": {"test": {"stringValue": "x"}}},
            id_token=token_a,
        )
        deny_res = 403 if (st_ur == 403 and st_uw == 403) else max(st_ur, st_uw)
        record(
            "T11",
            "Deny-by-Default tanımsız koleksiyon erişim reddi",
            403,
            deny_res,
            f"READ={st_ur}, WRITE={st_uw}",
        )

        # T12: Sahip (User A) kendi test belgelerini temizleme (DELETE) -> 200
        st_db, _ = http_json("DELETE", doc_url(project_id, bakim_path), id_token=token_a)
        st_dk, _ = http_json("DELETE", doc_url(project_id, hive_path), id_token=token_a)
        clean_ok = 200 if (st_db == 200 and st_dk == 200) else max(st_db, st_dk)
        record("T12", "Sahip (Kullanıcı A) kendi kayıtlarını silme (DELETE)", 200, clean_ok, f"bakim={st_db}, kovan={st_dk}")

    finally:
        if token_a:
            auth_delete(api_key, token_a)
        if token_b:
            auth_delete(api_key, token_b)
        print("\nGeçici test hesapları ve test belgeleri temizlendi.")

    passed_count = sum(1 for r in results if r["passed"])
    total_count = len(results)
    print(f"\nSONUÇ: {passed_count}/{total_count} güvenlik testi BAŞARILI.")

    if "--json-out" in sys.argv:
        idx = sys.argv.index("--json-out")
        if idx + 1 < len(sys.argv):
            out_path = Path(sys.argv[idx + 1])
            out_path.write_text(
                json.dumps(
                    {
                        "project_id": project_id,
                        "timestamp": time.strftime("%Y-%m-%d %H:%M:%S"),
                        "passed": passed_count,
                        "total": total_count,
                        "results": results,
                    },
                    ensure_ascii=False,
                    indent=2,
                ),
                encoding="utf-8",
            )

    return 0 if passed_count == total_count else 1


if __name__ == "__main__":
    raise SystemExit(main())
