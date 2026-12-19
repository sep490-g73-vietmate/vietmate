"""Task 3.1: compare embedding models for place search in Qdrant (GBR-04 candidate list).

Usage:
  python embed_eval.py <places.json> [--models m1,m2,...] [--out results.json]

places.json is the merged output of database/places (google_place_id, name, province, place_type,
summary, content). Each model's vectors go into a local Qdrant collection (embedded mode, no server);
the app would use the same collection layout on a Qdrant server.
"""
import argparse, json, os, re, statistics, time
from collections import defaultdict

from qdrant_client import QdrantClient, models as qm
from sentence_transformers import SentenceTransformer

HERE = os.path.dirname(os.path.abspath(__file__))

# model -> (query prefix, passage prefix); e5 models were trained with these prefixes
MODELS = {
    "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2": ("", ""),
    "intfloat/multilingual-e5-base": ("query: ", "passage: "),
    "BAAI/bge-m3": ("", ""),
}

TYPE_LABEL = {
    "MUSEUM": "bảo tàng", "PARK": "công viên", "RELIGIOUS_SITE": "chùa, đền, nhà thờ",
    "HISTORIC_SITE": "di tích", "BEACH": "biển", "NATURE": "du lịch tự nhiên", "SPORTS": "thể thao",
    "CULTURE": "văn hóa", "TOURIST_AREA": "khu du lịch", "ATTRACTION": "điểm tham quan",
    "RESTAURANT": "nhà hàng",
}


def passage(p):
    """Text embedded for a place: name, type, province and the start of the description."""
    desc = (p.get("summary") or p.get("content") or "")[:1000]
    return f"{p['name']}. {TYPE_LABEL.get(p['place_type'], '')}. {p['province'] or ''}. {desc}"


def build(client, name, model, prefix, places):
    t = time.time()
    vecs = model.encode([prefix + passage(p) for p in places], batch_size=32, normalize_embeddings=True,
                        show_progress_bar=False)
    encode_s = time.time() - t
    if client.collection_exists(name):
        client.delete_collection(name)
    client.create_collection(name, vectors_config=qm.VectorParams(size=vecs.shape[1], distance=qm.Distance.COSINE))
    client.upsert(name, points=[
        qm.PointStruct(id=i, vector=v.tolist(),
                       payload={"google_place_id": p["google_place_id"], "name": p["name"],
                                "province": p["province"], "place_type": p["place_type"]})
        for i, (p, v) in enumerate(zip(places, vecs))
    ])
    return vecs.shape[1], encode_s


def search(client, name, model, prefix, text, province=None, k=10):
    v = model.encode(prefix + text, normalize_embeddings=True).tolist()
    flt = None
    if province:
        flt = qm.Filter(must=[qm.FieldCondition(key="province", match=qm.MatchValue(value=province))])
    return [h.payload for h in client.query_points(name, query=v, query_filter=flt, limit=k).points]


def evaluate(client, name, model, qp, places, queries):
    res = {}

    # 1. named: a description of one place, no filter
    hits1 = hits5 = hits10 = 0
    rr, misses = [], []
    for item in queries["named"]:
        pat = re.compile(item["expect"], re.I)
        names = [h["name"] for h in search(client, name, model, qp, item["q"])]
        rank = next((i + 1 for i, n in enumerate(names) if pat.search(n)), None)
        hits1 += rank == 1
        hits5 += bool(rank and rank <= 5)
        hits10 += bool(rank)
        rr.append(1 / rank if rank else 0)
        if not rank or rank > 3:
            misses.append({"q": item["q"], "expect": item["expect"], "rank": rank, "top3": names[:3]})
    n = len(queries["named"])
    res["named"] = {"n": n, "hit@1": hits1 / n, "hit@5": hits5 / n, "hit@10": hits10 / n,
                    "mrr@10": sum(rr) / n, "misses": misses}

    # 2. category per (province, type): province written in the query vs. province as a Qdrant filter
    by_pt = defaultdict(list)
    for p in places:
        by_pt[(p["province"], p["place_type"])].append(p)
    in_text, filtered, baseline = [], [], []
    for (prov, ptype), group in sorted(by_pt.items(), key=lambda x: (x[0][0] or "", x[0][1])):
        if ptype not in queries["category"] or len(group) < 3 or not prov:
            continue
        q = queries["category"][ptype]
        top = search(client, name, model, qp, f"{q} ở {prov}")
        in_text.append(sum(h["province"] == prov and h["place_type"] == ptype for h in top) / min(10, len(group)))
        top = search(client, name, model, qp, q, province=prov)
        filtered.append(sum(h["place_type"] == ptype for h in top) / min(10, len(group)))
        in_prov = sum(len(g) for (pv, _), g in by_pt.items() if pv == prov)
        baseline.append(min(1.0, len(group) / in_prov * 10 / min(10, len(group))))
    res["category"] = {"n": len(in_text), "recall@10_province_in_text": statistics.mean(in_text),
                       "recall@10_province_filter": statistics.mean(filtered),
                       "recall@10_random_in_province": statistics.mean(baseline)}

    # 3. latency of one query (encode + search)
    t = time.time()
    for item in queries["named"]:
        search(client, name, model, qp, item["q"])
    res["query_ms"] = (time.time() - t) / n * 1000
    return res


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("places")
    ap.add_argument("--models", default=",".join(MODELS))
    ap.add_argument("--out", default=os.path.join(HERE, "results.json"))
    ap.add_argument("--qdrant", default=os.path.join(HERE, ".qdrant"), help="local Qdrant folder")
    args = ap.parse_args()

    places = [p for p in json.load(open(args.places, encoding="utf-8")) if p["place_type"] != "RESTAURANT"]
    queries = json.load(open(os.path.join(HERE, "queries.json"), encoding="utf-8"))
    client = QdrantClient(path=args.qdrant)

    results = json.load(open(args.out, encoding="utf-8")) if os.path.exists(args.out) else {}
    for model_name in args.models.split(","):
        qp, pp = MODELS.get(model_name, ("", ""))
        print(f"== {model_name}", flush=True)
        t = time.time()
        model = SentenceTransformer(model_name)
        load_s = time.time() - t
        coll = "places_" + re.sub(r"\W+", "_", model_name.split("/")[-1]).lower()
        dim, encode_s = build(client, coll, model, pp, places)
        r = evaluate(client, coll, model, qp, places, queries)
        r.update({"dim": dim, "places": len(places), "load_s": load_s, "encode_all_s": encode_s})
        results[model_name] = r
        print(json.dumps({k: v for k, v in r.items() if k != "named"}, ensure_ascii=False), flush=True)
        print(json.dumps({k: v for k, v in r["named"].items() if k != "misses"}), flush=True)
        json.dump(results, open(args.out, "w", encoding="utf-8"), ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
