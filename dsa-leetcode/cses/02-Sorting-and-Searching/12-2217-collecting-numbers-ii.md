# 12. Collecting Numbers II

> **CSES 2217** · [Task page](https://cses.fi/problemset/task/2217)
> **Difficulty** ★★★☆☆ · **Pattern** Delta update of a counted invariant
> **LeetCode cousin** none — pure CP (idea: incremental recomputation)
> **Harness** FastIO required

## 1. The problem

Same setup as file 11 — an array holding each of `1 … n` exactly once,
collected in increasing order by repeated left-to-right sweeps — plus
`m` swap operations. After **each** swap, print the round count.

**Input.** Line 1: `n` and `m`. Line 2: the permutation `x₁ … xₙ`.
Then `m` lines of `a b`: swap the numbers at **positions** `a`, `b`.

**Output.** `m` integers, one per line.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2 · 10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5 3
4 2 1 5 3
2 3
1 5
2 3

Output:
2
3
4
```

The start needs `3` rounds (file 11). The swaps give `4 1 2 5 3` → 2,
then `3 1 2 5 4` → 3, then `3 2 1 5 4` → 4.

## 2. What is really being asked

**The answer formula is already solved.** From file 11,
`rounds = 1 + #{k ∈ [2, n] : pos[k] < pos[k-1]}` with `pos[v]` the
index holding `v` — `n-1` indicator bits, one per consecutive value
pair, and the answer is `1 +` their sum.

**The real question is maintenance, not computation.** Can you update
a derived aggregate in `O(1)` when the underlying data changes
locally, instead of recomputing it? That is a caching instinct dressed
as a puzzle.

**And the locality is the crux.** A swap changes `pos` at only two
values, `u` and `v`. Bit `(k-1, k)` can flip only if `pos[k]` or
`pos[k-1]` moved — so at most four bits are in play,
`k ∈ {u, u+1, v, v+1}`. The pattern: **remove-old, mutate, add-new**.

## 3. Brute force

**The honest first idea.** Apply the swap, rerun the linear scan from
file 11, print. Correct, four lines.

**Cost.** Time `O(n · m)`, space `O(n)`.

```
n = m = 2·10⁵  ⇒  n · m = 4·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

Note the shape of the failure: the per-query algorithm is *already*
linear. With `2·10⁵` queries the budget that matters is per query, so
anything worse than `O(log n)` per swap is out.

## 4. Optimal approach

**Which bits can a swap touch?** Write the indicator as
`c(k) = 1 if pos[k] < pos[k-1] else 0`, defined for `k = 2 … n`, and
keep `rounds = 1 + Σ c(k)` as a running integer.

```
 values:  … u-1    u    u+1 …      … v-1    v    v+1 …
 pairs :      └c(u)─┘└c(u+1)┘          └c(v)─┘└c(v+1)┘

 a swap rewrites pos[u] and pos[v] only ⇒ every other
 c(k) reads two unchanged positions ⇒ ≤ 4 bits can flip
```

**Read it as:** the aggregate depends on each value's position, so
moving two values disturbs only the pairs those values belong to.
Here `u`, `v` are the values exchanged and `i`, `j` their positions.

**The update, in order** — old bits before mutating, new bits after.

```
K = dedup{ u, u+1, v, v+1 } ∩ [2, n]
for k in K:  rounds -= c(k)      // retract stale contribution
swap a[i], a[j];  pos[u] = j;  pos[v] = i
for k in K:  rounds += c(k)      // re-measure the same pairs
print rounds
```

**Worked trace — the sample's second swap** (positions 1 and 5, on
`4 1 2 5 3`, so `pos[1..5] = 2 3 5 1 4`):

```
u = a[1] = 4,  v = a[5] = 3   ⇒  K = {4, 5, 3}
 before:  c(4)= 1<5 → 1  c(5)= 4<1 → 0  c(3)= 5<3 → 0
          rounds 2 → 1
 swap  :  pos[4]=5, pos[3]=1
 after :  c(4)= 5<1 → 0  c(5)= 4<5 → 1  c(3)= 1<3 → 1
          rounds 1 → 3
 print 3  ✓
```

Build `pos` and `rounds` once in `O(n)`, then run that block per
query. The only subtlety is the dedup — `u` and `v` may be adjacent
values, so the raw candidate list can repeat.

**Invariant.** Between queries, `pos` is the exact inverse of `a` and
`rounds` equals `1 + Σ c(k)` for the current array — every query
restores both halves before printing.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[] pos;

    // does value k start a new round?
    static int c(int k) {
        return pos[k] < pos[k - 1] ? 1 : 0;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        int[] a = new int[n + 1];
        pos = new int[n + 2];
        for (int i = 1; i <= n; i++) {
            a[i] = io.nextInt();
            pos[a[i]] = i;
        }
        int rounds = 1;
        for (int k = 2; k <= n; k++) rounds += c(k);

        int[] uniq = new int[4];
        for (int q = 0; q < m; q++) {
            int i = io.nextInt(), j = io.nextInt();
            int u = a[i], v = a[j];
            int[] cand = { u, u + 1, v, v + 1 };
            int cnt = 0;
            for (int t = 0; t < 4; t++) {
                int k = cand[t];
                if (k < 2 || k > n) continue;
                boolean dup = false;      // u,v may be adjacent
                for (int s = 0; s < cnt; s++)
                    if (uniq[s] == k) dup = true;
                if (!dup) uniq[cnt++] = k;
            }
            for (int t = 0; t < cnt; t++) rounds -= c(uniq[t]);
            a[i] = v; a[j] = u;           // mutate both arrays
            pos[u] = j; pos[v] = i;
            for (int t = 0; t < cnt; t++) rounds += c(uniq[t]);
            io.println(rounds);
        }
        io.flush();
    }

    // ---------- reusable harness ----------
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

`pos` is sized `n + 2` so `u + 1` is a legal index even at `u = n`;
the `k > n` guard keeps that slot out of the logic.

## 6. Complexity

| Approach | Time | Space | Verdict at n = m = 2·10⁵ |
|---|---|---|---|
| Rescan per swap | `O(n·m)` | `O(n)` | ~400 s — TLE |
| Delta update | `O(n + m)` | `O(n)` | Accepted, ~10⁶ ops |

Per query: four bit reads before, four after — a genuine `O(1)`.

## 7. Gotchas

- **Deduplicate the candidate set.** If `v = u + 1` the raw list is
  `{u, u+1, u+1, u+2}`; the repeat cancels here but corrupts the count
  under any asymmetric update. The sample's first and third swaps both
  hit this case — dedup and stop worrying.
- **Update `a` and `pos` together.** Forgetting `a[i] = v; a[j] = u;`
  leaves the *next* query reading stale `u`, `v`. Query one still
  prints right, so the sample passes while every real test fails.
- **Retract before mutating, add after.** Reversing that order
  subtracts new bits from a total built on old ones — a silent
  off-by-a-few that no small test catches.
- **Clip `k` to `[2, n]`.** Neither `c(1)` nor `c(n+1)` exists; a
  missing low guard reads `pos[0] = 0`, which always compares "less".
- **`m` lines of output need one `StringBuilder`.** A `println` per
  query is toolkit trap 2 and costs more than the algorithm does.
  (`a = b` needs no special case: retract/re-add restores the bits.)

## 8. Interview angle

- **What is probed:** incremental maintenance — "a cached aggregate's
  source data mutates, how much do you recompute?" Answer: find the
  aggregate's *support* and touch only that. Materialised views and
  React re-renders are the same idea.
- **The follow-up:** "prove only four pairs change." `c(k)` reads
  exactly `pos[k]` and `pos[k-1]`, a swap writes exactly two entries
  of `pos`, so the affected set is `{u, u+1, v, v+1}`.
- **The second follow-up:** "now the operations are range reversals."
  Locality collapses — a reversal moves `O(n)` positions — and you
  need a balanced BST or sqrt decomposition. Knowing *when* the delta
  trick stops working is worth as much as the trick.
- **Transfers to:** LC 307 (Range Sum Query - Mutable) — the same
  instinct with a Fenwick tree behind it — and any "answer after each
  update" problem whose naive recompute is already linear.
