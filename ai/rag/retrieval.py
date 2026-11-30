"""RAG step: hybrid BM25 + Qdrant semantic retrieval with Vietnamese normalization, metadata pre-filtering,
query cache, deduplication, and diversity + geo-proximity reranking.
"""
import math, os, re, sys, unicodedata
from collections import OrderedDict
_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)

from common import load_places, retrieve as keyword_retrieve
from gemini import embed_query, post_json, setting

COLLECTION = "vietmate_places"
_EMBED_CACHE = OrderedDict()
_CACHE_MAX = 256

ABBREVS = {
    "tp": "thành phố", "kdl": "khu du lịch", "vqg": "vườn quốc gia", "bt": "bảo tàng",
    "dn": "đà nẵng", "dl": "đà lạt", "nt": "nha trang", "pq": "phú quốc",
    "hl": "hạ long", "vt": "vũng tàu", "qn": "quy nhơn", "tphcm": "hồ chí minh", "sg": "hồ chí minh"
}

ALIASES = {
    "ba na": "bà nà hills", "bana": "bà nà hills", "sapa": "sa pa", "qui nhon": "quy nhơn",
    "ky co": "kỳ co", "eo gio": "eo gió", "ma pi leng": "mã pì lèng", "hoian": "hội an",
    "dalat": "đà lạt", "phuquoc": "phú quốc", "nhatrang": "nha trang"
}

DEST_ALIASES = {
    "hà giang": ("Tuyên Quang", ("hà giang", "đồng văn", "quản bạ", "mèo vạc", "yên minh", "vị xuyên", "hoàng su phì", "lũng cú", "mã pì lèng")),
    "đồng văn": ("Tuyên Quang", ("đồng văn", "lũng cú", "mã pì lèng", "mèo vạc", "hà giang")),
    "đà lạt": ("Lâm Đồng", ("đà lạt", "lạc dương", "đức trọng", "lâm hà", "xuân hương", "tuyền lâm")),
    "mũi né": ("Lâm Đồng", ("mũi né", "phan thiết", "bình thuận", "hàm tiến")),
    "phan thiết": ("Lâm Đồng", ("phan thiết", "mũi né", "bình thuận")),
    "bình thuận": ("Lâm Đồng", ("bình thuận", "phan thiết", "mũi né", "phú quý")),
    "hội an": ("Đà Nẵng", ("hội an", "cẩm châu", "cẩm thanh", "cẩm nam", "cù lao chàm", "quảng nam")),
    "quảng nam": ("Đà Nẵng", ("hội an", "mỹ sơn", "tam kỳ", "quảng nam")),
    "sa pa": ("Lào Cai", ("sa pa", "sapa", "fansipan", "bản cát cát", "ô quy hồ")),
    "sapa": ("Lào Cai", ("sa pa", "sapa", "fansipan", "bản cát cát", "ô quy hồ")),
    "nha trang": ("Khánh Hòa", ("nha trang", "vĩnh nguyên", "hòn tre", "cam ranh")),
    "phú quốc": ("An Giang", ("phú quốc", "an thới", "dương đông", "hàm ninh", "gành dầu", "hòn thơm")),
    "kiên giang": ("An Giang", ("phú quốc", "rạch giá", "hà tiên", "kiên giang")),
    "quy nhơn": ("Gia Lai", ("quy nhơn", "qui nhơn", "kỳ co", "eo gió", "nhơn lý", "bình định")),
    "qui nhơn": ("Gia Lai", ("quy nhơn", "qui nhơn", "kỳ co", "eo gió", "nhơn lý", "bình định")),
    "bình định": ("Gia Lai", ("quy nhơn", "qui nhơn", "tây sơn", "tuy phước", "phù cát", "bình định")),
    "vũng tàu": ("Hồ Chí Minh", ("vũng tàu", "bà rịa", "côn đảo", "hồ tràm")),
    "bà rịa": ("Hồ Chí Minh", ("vũng tàu", "bà rịa", "côn đảo", "hồ tràm")),
    "sài gòn": ("Hồ Chí Minh", ()),
    "hạ long": ("Quảng Ninh", ("hạ long", "bãi cháy", "tuần châu", "hòn gai")),
    "phú yên": ("Đắk Lắk", ("tuy hòa", "phú yên", "gành đá đĩa", "bãi xép")),
    "tuy hòa": ("Đắk Lắk", ("tuy hòa", "phú yên", "gành đá đĩa")),
    "quảng bình": ("Quảng Trị", ("phong nha", "đồng hới", "quảng bình", "bố trạch")),
    "phong nha": ("Quảng Trị", ("phong nha", "bố trạch", "quảng bình")),
    "mộc châu": ("Sơn La", ("mộc châu", "vân hồ")),
    "tam đảo": ("Phú Thọ", ("tam đảo", "vĩnh phúc")),
    "hòa bình": ("Phú Thọ", ("hòa bình", "hoà bình", "mai châu")),
    "mai châu": ("Phú Thọ", ("mai châu", "hòa bình", "hoà bình")),
}


def norm_ascii(s):
    if not s:
        return ""
    nfd = unicodedata.normalize("NFD", s.lower())
    no_marks = "".join(ch for ch in nfd if not unicodedata.combining(ch)).replace("đ", "d")
    return re.sub(r"[^a-z0-9]+", " ", no_marks).strip()


def normalize_and_expand(text):
    if not text:
        return ""
    nfc = unicodedata.normalize("NFC", text.lower())
    tokens = [ABBREVS.get(t, t) for t in re.sub(r"[^\w]+", " ", nfc).split() if t]
    joined = " ".join(tokens)
    asc = f" {norm_ascii(joined)} "
    extras = [canon for alias, canon in ALIASES.items() if f" {alias} " in asc and canon not in joined]
    return f"{joined} {' '.join(extras)}".strip() if extras else joined


def cached_embed_query(q):
    key = normalize_and_expand(q)
    if key in _EMBED_CACHE:
        _EMBED_CACHE.move_to_end(key)
        return _EMBED_CACHE[key]
    vec = embed_query(key or q)
    _EMBED_CACHE[key] = vec
    if len(_EMBED_CACHE) > _CACHE_MAX:
        _EMBED_CACHE.popitem(last=False)
    return vec


def bm25_rank(pool, query, k1=1.5, b=0.75):
    if not pool:
        return []
    q_terms = normalize_and_expand(query).split()
    q_asc = norm_ascii(query).split()
    all_q = list(dict.fromkeys([f"acc:{t}" for t in q_terms if len(t) >= 2] + [f"asc:{t}" for t in q_asc if len(t) >= 2]))
    if not all_q:
        return pool
    docs_tf = []
    df = {}
    total_len = 0
    for p in pool:
        name_txt = normalize_and_expand(p.get("name") or "")
        body_txt = normalize_and_expand(f"{p.get('place_type') or ''} {p.get('address') or ''} {p.get('summary') or ''}")
        tf = {}
        dl = 0
        for t in name_txt.split():
            tf[f"acc:{t}"] = tf.get(f"acc:{t}", 0) + 3
            dl += 3
        for t in norm_ascii(name_txt).split():
            tf[f"asc:{t}"] = tf.get(f"asc:{t}", 0) + 3
            dl += 3
        for t in body_txt.split():
            tf[f"acc:{t}"] = tf.get(f"acc:{t}", 0) + 1
            dl += 1
        for t in norm_ascii(body_txt).split():
            tf[f"asc:{t}"] = tf.get(f"asc:{t}", 0) + 1
            dl += 1
        docs_tf.append((tf, max(1, dl)))
        total_len += max(1, dl)
        for ut in tf:
            df[ut] = df.get(ut, 0) + 1

    avg_dl = total_len / len(pool)
    n_docs = len(pool)
    scored = []
    for idx, p in enumerate(pool):
        tf, dl = docs_tf[idx]
        norm_f = k1 * (1.0 - b + b * (dl / avg_dl))
        s = 0.0
        for qt in all_q:
            f = tf.get(qt, 0)
            if f > 0:
                idf = math.log(1.0 + (n_docs - df.get(qt, 0) + 0.5) / (df.get(qt, 0) + 0.5))
                s += idf * (f * (k1 + 1.0)) / (f + norm_f)
        scored.append((s, float(p.get("rating") or 0.0), p))
    scored.sort(key=lambda x: (x[0], x[1]), reverse=True)
    return [x[2] for x in scored]


def resolve_province_and_pool(places, province_or_dest):
    raw = (province_or_dest or "").strip()
    low = unicodedata.normalize("NFC", raw.lower())
    direct = [p for p in places if p.get("province") == raw]
    if direct:
        return raw, direct
    alias = DEST_ALIASES.get(low)
    if not alias:
        asc = norm_ascii(low)
        for k, v in DEST_ALIASES.items():
            if k in low or norm_ascii(k) == asc:
                alias = v
                break
    if alias:
        db_prov, sub_kws = alias
        prov_pool = [p for p in places if p.get("province") == db_prov]
        if sub_kws:
            sub_pool = [
                p for p in prov_pool
                if any(kw in ((p.get("address") or "") + " " + (p.get("name") or "")).lower() for kw in sub_kws)
            ]
            if len(sub_pool) >= 4:
                return db_prov, sub_pool
        return db_prov, prov_pool
    sub = [p for p in places if low and (low in (p.get("province") or "").lower() or low in (p.get("address") or "").lower())]
    return raw, sub


def _key(name, province, address):
    return (name or "").strip().lower(), province or "", (address or "").strip().lower()


class Retriever:
    def __init__(self, places=None):
        self.places = places or load_places()
        self.by_key = {_key(p["name"], p["province"], p.get("address")): p for p in self.places}
        self.by_id = {p["google_place_id"]: p for p in self.places}
        self.by_name = {}
        for p in self.places:
            self.by_name.setdefault(((p["name"] or "").strip().lower(), p["province"]), p)
        self.url, self.api_key = (setting("QDRANT_URL") or "").rstrip("/"), setting("QDRANT_API_KEY")

    def _search(self, vector, province, restaurants, limit):
        in_province = {"key": "province", "match": {"value": province}}
        restaurant = {"key": "place_type", "match": {"value": "RESTAURANT"}}
        flt = {"must": [in_province, restaurant]} if restaurants else {"must": [in_province], "must_not": [restaurant]}
        res = post_json(f"{self.url}/collections/{COLLECTION}/points/search",
                        {"vector": vector, "limit": limit, "filter": flt, "with_payload": True},
                        {"api-key": self.api_key}, timeout=20)
        out = []
        for hit in res["result"]:
            pl = hit["payload"]
            p = self.by_id.get(pl.get("google_place_id")) \
                or self.by_key.get(_key(pl.get("name"), pl.get("province"), pl.get("address"))) \
                or self.by_name.get(((pl.get("name") or "").strip().lower(), pl.get("province")))
            if p and p not in out:
                out.append(p)
        return out

    def candidates(self, province, query, k=20, restaurants=6, seed=0):
        """Returns (places, method). Combines Qdrant semantic search with BM25 lexical fusion."""
        db_prov, sub_pool = resolve_province_and_pool(self.places, province)
        rewritten = normalize_and_expand(f"{query} {province}")
        sight_target = max(1, k - restaurants)

        sights_pool = [p for p in sub_pool if p.get("place_type") != "RESTAURANT"]
        foods_pool = [p for p in sub_pool if p.get("place_type") == "RESTAURANT"]
        bm25_sights = bm25_rank(sights_pool, rewritten)
        bm25_foods = bm25_rank(foods_pool, f"nhà hàng đặc sản {rewritten}")

        is_subregion = (db_prov != province and len(sub_pool) > 0 and len(sub_pool) < len([p for p in self.places if p.get("province") == db_prov]))
        if not is_subregion and self.url and self.api_key:
            try:
                vector = cached_embed_query(rewritten)
                vec_sights = self._search(vector, db_prov, False, k * 2)
                vec_foods = self._search(vector, db_prov, True, restaurants * 2)
                if vec_sights:
                    fused_sights = _rrf_merge(vec_sights, bm25_sights, sight_target)
                    fused_foods = _rrf_merge(vec_foods, bm25_foods, restaurants)
                    return (fused_sights + fused_foods)[:k], "hybrid_qdrant_bm25"
            except Exception as e:
                print(f"  qdrant retrieval failed: {e!r}", flush=True)

        if bm25_sights or bm25_foods:
            return (bm25_sights[:sight_target] + bm25_foods[:restaurants])[:k], "bm25_pre_filtered"
        return keyword_retrieve(self.places, db_prov, query.split(","), k=k, restaurants=restaurants, seed=seed), "keyword"


def _rrf_merge(vec_list, bm25_list, limit):
    scores = {}
    by_id = {}
    for r, p in enumerate(vec_list, 1):
        pid = p["google_place_id"]
        by_id[pid] = p
        scores[pid] = scores.get(pid, 0.0) + 1.0 / (60.0 + r)
    for r, p in enumerate(bm25_list, 1):
        pid = p["google_place_id"]
        by_id[pid] = p
        scores[pid] = scores.get(pid, 0.0) + 1.0 / (60.0 + r)
    ranked_ids = sorted(scores.keys(), key=lambda pid: scores[pid], reverse=True)
    return [by_id[pid] for pid in ranked_ids[:limit]]
