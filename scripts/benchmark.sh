#!/usr/bin/env bash
set -euo pipefail

BASE="http://localhost:8080"
N=5000
C=50

rule() { printf '%s\n' "------------------------------------------------------------"; }

echo
echo "TYPEAHEAD PERFORMANCE BENCHMARK"
echo "requests/test: $N   concurrency: $C"
rule

echo
echo "[1/4] Latency — cache HIT path (hot prefix 'goog')"
echo
curl -s "$BASE/suggest?q=goog" > /dev/null
hey -n "$N" -c "$C" "$BASE/suggest?q=goog" | grep -A 8 "Latency distribution"
rule

echo
echo "[2/4] Latency — trie path, cache bypassed (trending mode)"
echo
hey -n "$N" -c "$C" "$BASE/suggest?q=goog&mode=trending" | grep -A 8 "Latency distribution"
rule

echo
echo "[3/4] Cache hit rate (repeated popular prefixes)"
echo
for p in goog map ebay yaho; do
  for _ in $(seq 1 200); do curl -s "$BASE/suggest?q=$p" > /dev/null; done
done
echo "per-node cache stats:"
curl -s "$BASE/cache/stats"
echo
echo
curl -s "$BASE/cache/stats" | tr ',' '\n' | grep -o '"hits":[0-9]*\|"misses":[0-9]*' \
  | awk -F: '/hits/{h+=$2} /misses/{m+=$2} END{
      if (h+m>0) printf "aggregate hit rate: %.1f%% (%d hits / %d total)\n", 100*h/(h+m), h, h+m;
      else print "no cache traffic recorded";
    }'
rule

echo
echo "[4/4] Write reduction through batching"
echo
SEARCHES=1000
echo "submitting $SEARCHES searches across 5 repeated queries..."
for i in $(seq 1 "$SEARCHES"); do
  case $((i % 5)) in
    0) Q="iphone";;
    1) Q="ipad";;
    2) Q="macbook";;
    3) Q="airpods";;
    *) Q="ipod";;
  esac
  curl -s -X POST "$BASE/search" -H "Content-Type: application/json" -d "{\"query\":\"$Q\"}" > /dev/null
done
echo "waiting 6s for the buffer to flush..."
sleep 6
echo "write-buffer stats:"
curl -s "$BASE/stats"
echo
echo
curl -s "$BASE/stats" | tr ',' '\n' | grep -o '"searches_received":[0-9]*\|"rows_written":[0-9]*' \
  | awk -F: '/searches_received/{s=$2} /rows_written/{r=$2} END{
      if (r>0) printf "write reduction: %d searches -> %d db rows  (%.1fx fewer writes)\n", s, r, s/r;
    }'
rule
echo
echo "done."
echo
