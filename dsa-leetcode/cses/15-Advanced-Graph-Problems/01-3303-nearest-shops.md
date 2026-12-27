# 01. Nearest Shops

> **CSES 3303** · [Task page](https://cses.fi/problemset/task/3303)
> **Difficulty** ★★★★☆ · **Pattern** Multi-source BFS + top-2 labels
> **LeetCode cousin** none — pure CP. The nearest half is Rotting
> Oranges (LC 994); the "exclude your own source" half has no LC twin
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and `m` bidirectional roads; `k` cities have an
anime shop. Your own local shop does not count: for **every** city,
print the number of roads on the shortest walk to a *different* city
that has a shop.

**Input.** First line `n`, `m`, `k`. Second line the `k` shop cities.
Then `m` lines `a b` — a road between city `a` and city `b`.

**Output.** `n` integers: for each city the minimum distance to another
city with a shop, or `-1` if no such city is reachable.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 10⁵` |
| `m` | `0 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
9 6 4
2 4 5 7
1 2
1 3
1 8
2 4
3 4
5 6

Output
1 1 1 1 -1 1 -1 2 -1
```

City `2` is itself a shop, so its own `0` is banned and the answer is
the road to shop `4`. City `5` is a shop whose component `{5, 6}`
holds no *other* shop, so `5` prints `-1` while neighbour `6`
prints `1`.

---

## 2. What is really being asked

**Plain multi-source BFS answers the wrong question.** Seed every shop
at `0`, flood, and each city gets its distance to the nearest shop —
so every shop city reports `0`, exactly what the statement forbids.
The story ("you already know your local shop") is a costume for a
constraint on the *source*, not on the distance. What we want is
`min over shops u ≠ v of dist(v, u)`, and recomputing that per city is
`k` separate BFS runs.

**The composed idea is: multi-source BFS + a second-best trick.**
Store not one number per city but the two best
`(distance, which shop it came from)` pairs whose labels are
**distinct**. City `v` then reads whichever pair carries a label that
is not `v`. A shop city owns slot 1 with its own label at distance
`0`, so it reads slot 2; every other city reads slot 1. Same shape as
"second minimum with a different colour", lifted onto a BFS
frontier — and Section 4 proves two slots are always enough.

---

## 3. Brute force

Out loud: "run a BFS from every shop; when writing into city `v`,
skip the run whose source is `v`." Honest and obviously correct.

**Cost.** Time `O(k · (n + m))`, space `O(n + m)`.

```
k = 10⁵ ,  n + m = 3·10⁵
k · (n + m) = 10⁵ × 3·10⁵ = 3 × 10¹⁰ edge relaxations
Java does ~10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one BFS is cheap, `k` of them is three hundred seconds.

**The naive fix that also fails.** "One multi-source BFS, then delete
each shop and re-flood." Still one BFS per shop, the same `3·10¹⁰`.
The exclusion has to ride *inside* a single sweep.

---

## 4. Optimal approach

Each city keeps two slots; slot `i` holds `(dᵢ, sᵢ)` — a walk of
length `dᵢ` reaching a shop labelled `sᵢ`, with `s1 ≠ s2` enforced.
Without that distinctness a city next to one shop fills both slots
with it and loses the runner-up it actually needs.

BFS runs over *states* `(city, label)`, not cities. A state is
accepted only if its label is new there and a slot is free, so each
city enters the queue at most twice and the sweep stays linear.

```
 shops: 2, 4, 5, 7          label written next to each slot

        8 (2,lab2) (2,lab4)
        |
        1 (1,lab2) (1,lab4)
       / \
      2   3   (1,lab2) (1,lab4)
      |\ /
      | 4                    5 ── 6        7
      \_/
   2: (0,lab2) (1,lab4)      5: (0,lab5)   7: (0,lab7)
   4: (0,lab4) (1,lab2)      6: (1,lab5)

 answers
   1: slot1 label 2 ≠ 1 → 1    2: label 2 = 2, use #2 → 1
   5: label 5 = 5, no #2 → -1  8: slot1 label 2 ≠ 8   → 2
```

**The steps.**

1. Build the graph as CSR arrays (`head`, `nxt`, `to`) — no
   `ArrayList<Integer>`, per trap 6 in the toolkit.
2. Seed each shop `s` with `s1[s] = s`, `d1[s] = 0`, push `(s, s)`.
   All seeds sit at `0`, so the queue starts monotone.
3. Pop `(u, lab)`; its distance is `d1[u]` when `s1[u] == lab`, else
   `d2[u]` — no need to store it in the queue.
4. For each neighbour `w`: skip if `lab` already occupies a slot
   there, else fill the first free slot with `d + 1` and push
   `(w, lab)`. Both slots full ⇒ discard. That is what caps the work.
5. Read out: `s1[v] == 0` → `-1`; `s1[v] ≠ v` → `d1[v]`; else `v` is
   a shop, so `d2[v]` when slot 2 is filled and `-1` when it is not.

**Why two slots suffice.** Let `v`'s true answer come from shop
`u ≠ v` along `v — w — … — u`, so `dist(v,u) = 1 + dist(w,u)`. If `w`
stored `u`, `v` sees it. If not, `w`'s slots hold `s1, s2`, both `≠ u`
and both at distance `≤ dist(w,u)` (BFS fills slots in non-decreasing
order). Since `s1 ≠ s2`, one of them is `≠ v`, and relaxing it hands
`v` a value `≤ 1 + dist(w,u) = dist(v,u)`. So the computed number
never exceeds the truth — and it is realised by a real walk to a real
foreign shop, so it never falls below it either.

**Invariant.** After the queue drains, city `v` holds the two smallest
distances to shops with pairwise distinct labels, and the queue is
processed in non-decreasing distance order.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();
        int[] shop = new int[k];
        for (int i = 0; i < k; i++) shop[i] = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m], to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        // two best labels per city; label 0 means "slot empty"
        int[] s1 = new int[n + 1], s2 = new int[n + 1];
        int[] d1 = new int[n + 1], d2 = new int[n + 1];
        int[] qn = new int[2 * n + 2], ql = new int[2 * n + 2];
        int hd = 0, tl = 0;

        for (int i = 0; i < k; i++) {
            int s = shop[i];
            if (s1[s] == 0) {          // guard duplicate shop input
                s1[s] = s; d1[s] = 0;
                qn[tl] = s; ql[tl] = s; tl++;
            }
        }

        while (hd < tl) {
            int u = qn[hd], lab = ql[hd]; hd++;
            int d = (s1[u] == lab) ? d1[u] : d2[u];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int w = to[e];
                if (s1[w] == lab || s2[w] == lab) continue;
                if (s1[w] == 0) {
                    s1[w] = lab; d1[w] = d + 1;
                    qn[tl] = w; ql[tl] = lab; tl++;
                } else if (s2[w] == 0) {
                    s2[w] = lab; d2[w] = d + 1;
                    qn[tl] = w; ql[tl] = lab; tl++;
                }
            }
        }

        for (int v = 1; v <= n; v++) {
            int ans;
            if (s1[v] == 0) ans = -1;         // no shop reachable
            else if (s1[v] != v) ans = d1[v]; // best label is foreign
            else if (s2[v] != 0) ans = d2[v]; // v is a shop: take #2
            else ans = -1;
            io.print(ans);
            io.print(v == n ? "\n" : " ");
        }
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| BFS per shop | `O(k·(n+m))` | `O(n+m)` | `3·10¹⁰` — TLE |
| Plain multi-source BFS | `O(n+m)` | `O(n+m)` | fast but **wrong** |
| Top-2 label BFS | `O(n+m)` | `O(n+m)` | `~10⁶` — comfortable |

Two slots double the queue and the edge scans — constant `2`, not
`k`. The whole run is a handful of milliseconds.

---

## 7. Gotchas

- **Label `0` as the empty marker only works because cities are
  1-indexed.** Re-index to `0`-based and city `0` looks like an empty
  slot forever; switch the sentinel to `-1` if you do.
- **The `s1[w] == lab || s2[w] == lab` guard is correctness, not
  speed.** Drop it and a city next to shop `s` fills both slots with
  `s`; that shop city then reads its own label from slot 2 and
  prints `0`.
- **Queue capacity is `2n`, not `n`** — sizing at `n + 1` throws
  `ArrayIndexOutOfBoundsException` on the first second label.
- **`m` can be `0`.** `new int[0]` is legal; code that assumes one
  edge exists, or reads roads before the shop line, is not.
- **Disconnection is the normal case here.** A lone shop prints `-1`,
  and so does an isolated non-shop city — same output, two reasons.
  And don't `println` per city: one `StringBuilder`, one flush.

---

## 8. Interview angle

- The probe is whether you notice multi-source BFS answers a
  *different* question. Blurting "multi-source BFS" is the trap; the
  interviewer is already holding "what does city 2 print?"
- Natural follow-up: **the t-th nearest distinct shop.** Same
  machinery with `t + 1` distinct-label slots, and the proof above
  goes through verbatim with `t + 1` in place of `2`.
- Weighted variant swaps the FIFO queue for a priority queue and the
  argument is unchanged — Dijkstra with labels, which is how "nearest
  facility of a different owner" is answered in real routing systems.
- Transfers to LC 994 / LC 1091 for the flood, and to LC 2045
  (Second Minimum Time to Reach Destination) for the two-slot idea.
