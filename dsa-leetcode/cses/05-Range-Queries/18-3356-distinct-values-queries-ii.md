# 18. Distinct Values Queries II

> **CSES 3356** · [Task page](https://cses.fi/problemset/task/3356)
> **Difficulty** ★★★★★ · **Pattern** Max over prev-occurrence array
> **LeetCode cousin** none — pure CP; the nearest relative is LC 1081
> (Smallest Subsequence), which also runs on "previous occurrence"
> **Harness** FastIO required

---

## 1. The problem

You have an array of `n` integers and `q` operations of two kinds:

- `1 k u` — set position `k` to value `u`
- `2 a b` — are **all** values in `x[a..b]` distinct?

**Input.** Line 1: `n` and `q`. Line 2: the `n` starting values. Then
`q` lines, each in one of the two forms above.

**Output.** For each type-2 operation print `YES` or `NO`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ`, `u` | `1 ≤ xᵢ, u ≤ 10⁹` |
| `k` | `1 ≤ k ≤ n` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
5 4
3 2 7 2 8
2 3 5
2 2 5
1 2 9
2 2 5

Output
YES
NO
YES
```

`x = 3 2 7 2 8`. Window `[3,5]` is `7 2 8` — distinct, `YES`. Window
`[2,5]` is `2 7 2 8` — the two `2`s collide, `NO`. After setting
position `2` to `9`, the window is `9 7 2 8` — distinct again, `YES`.

---

## 2. What is really being asked

**Counting distinct values is hard; *detecting a duplicate* is not.**
The previous file needed the exact count and paid with an offline
sweep. Here the question is only a yes/no, and a yes/no can be built
from a single number per position.

**Define `prev[i]` = the largest `j < i` with `x[j] = x[i]`, or `0`.**
Then the window `[a,b]` contains a duplicate **iff** some `i` in
`[a,b]` has `prev[i] ≥ a` — because that `prev[i]` is itself a position
inside the window holding the same value. So:

```
all distinct in [a, b]   ⇔   max( prev[i] : a ≤ i ≤ b )  <  a
```

**Read it as:** a duplicate inside the window is exactly a
back-pointer that does not escape the window, so the largest
back-pointer in the window decides the whole question.

- `prev[i] = 0` means "first occurrence so far", and `0 < a` always
- only the **maximum** matters, so this is a plain range-max query

**That turns the problem into two standard pieces.** A segment tree for
range max with point updates, and, on the side, a way to maintain
`prev[]` when one cell changes. The second piece is where the real work
is: one assignment can change `prev` at up to **three** positions.

**Structure verdict.** Iterative segment tree for range max — no lazy
(point updates only), no BIT (max has no inverse), no offline sweep
(updates are interleaved with queries, so offline is dead).

---

## 3. Brute force

**The honest first answer.** For a type-2 operation, walk `a..b` with a
`HashSet` and stop at the first repeat. For a type-1, just assign.

**Cost.** Time `O(q·n)`, space `O(n)`.

```
n = 2·10⁵ , q = 2·10⁵
q · n = 4·10¹⁰ set insertions
Java  ≈ 10⁷ boxed ops/s  ⇒  ~4000 s
```

**Read it as:** four thousand seconds against a one-second limit, using
the toolkit's *boxed* budget because a `HashSet<Integer>` allocates on
every insert.

- the early exit does not help: the adversary sends all-distinct
  windows, where the scan must run to the end
- `q · n` is the worst case and the tests contain it

**The tempting half-fix that also dies.** "Reuse the previous file's
BIT of last occurrences." That structure is built by sweeping `b` left
to right offline; an update in the middle of the query stream
invalidates every mark placed after it. Offline is not available here,
and saying so out loud is worth points.

---

## 4. Optimal approach

### `prev[]` and the range max

```
 pos      1   2   3   4   5
 value    3   2   7   2   8
 prev     0   0   0   2   0
                      └──────── x[4] = 2 last appeared at position 2

 query [3,5] : max(prev[3..5]) = max(0, 2, 0) = 2 , and 2 < 3 → YES
 query [2,5] : max(prev[2..5]) = max(0, 0, 2, 0) = 2 , 2 ≥ 2 → NO
```

**Read it as:** the back-pointer from position `4` reaches position
`2`; a window starting at `3` does not contain position `2`, so no
duplicate is visible, while a window starting at `2` does.

### Maintaining `prev[]` under one assignment

Keep, for each distinct value, the **sorted set of positions** holding
it. Setting `x[k] = u` is a removal from one set and an insertion into
another, and it disturbs at most three back-pointers:

```
 before:  value v at positions … P  k  N …      (P = pred, N = succ)
          prev[k] = P        prev[N] = k

 remove k from v's set:
          prev[N] ← P                      ① N now points past k

 insert k into u's set, between P' and N':
          prev[k] ← P'                     ② k gets its new pointer
          prev[N'] ← k                     ③ N' now points at k
```

**Read it as:** deleting a position heals the gap it leaves behind, and
inserting a position splices itself into the chain — three segment-tree
point updates in total, each `O(log n)`.

- `P`, `N` are the predecessor and successor of `k` among the positions
  that hold the *old* value; either may be absent, and absent means `0`
- `P'`, `N'` are the same for the *new* value
- if the new value equals the old value, nothing changes at all — bail
  out early, or you will corrupt the sets

### The iterative segment tree for range max

Max **is** commutative and idempotent, so — unlike the max-subarray
tree two files back — this tree needs **no power-of-two padding**. The
leaves may sit in a rotated order and the answer is still right.

```
 tr has length 2n , leaf for position i (1-indexed) is tr[n + i - 1]

 update: write the leaf, then walk up
         p >>= 1 ;  tr[p] = max(tr[2p], tr[2p+1])

 query [l, r]  (0-indexed, inclusive), half-open frontier l+n .. r+n+1
         if (l & 1) res = max(res, tr[l++])
         if (r & 1) res = max(res, tr[--r])
         l >>= 1 ; r >>= 1
```

**Read it as:** climb from both ends; whenever a frontier index is a
right child, its subtree lies wholly inside the range, so take it and
step inward. Identity for max here is `0`, which is safe because every
`prev` value is `≥ 0`.

**Invariant.** After every operation, `tr[n + i - 1] = prev[i]` for
every `i`, and each internal node holds the max of its slice.

**Indexing convention.** Positions `k`, `a`, `b` from the input are
**1-indexed**; `prev` values are 1-indexed positions with `0` meaning
"none"; the tree leaf for position `i` is at `n + i − 1`, and `qmax`
takes **0-indexed inclusive** bounds, so the call is
`qmax(a − 1, b − 1)`. Convert once, at the boundary.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.TreeSet;

public class Main {

    static int n;
    static int[] tr;                  // size 2n, leaves at n .. 2n-1

    static void setPos(int i, int v) {    // i is 0-indexed
        int p = n + i;
        tr[p] = v;
        for (p >>= 1; p >= 1; p >>= 1)
            tr[p] = Math.max(tr[2 * p], tr[2 * p + 1]);
    }

    static int qmax(int l, int r) {       // 0-indexed, inclusive
        int res = 0;                      // 0 is the identity
        for (l += n, r += n + 1; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) != 0) res = Math.max(res, tr[l++]);
            if ((r & 1) != 0) res = Math.max(res, tr[--r]);
        }
        return res;
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();

        int[] a = new int[n + 1];
        int[] pool = new int[n + q];
        int pc = 0;
        for (int i = 1; i <= n; i++) {
            a[i] = io.nextInt();
            pool[pc++] = a[i];
        }
        int[] ty = new int[q], f1 = new int[q], f2 = new int[q];
        for (int t = 0; t < q; t++) {
            ty[t] = io.nextInt();
            f1[t] = io.nextInt();
            f2[t] = io.nextInt();
            if (ty[t] == 1) pool[pc++] = f2[t];   // future values too
        }

        // compress every value that will ever exist
        int[] srt = Arrays.copyOf(pool, pc);
        Arrays.sort(srt);
        int u = 0;
        for (int i = 0; i < pc; i++)
            if (i == 0 || srt[i] != srt[i - 1]) srt[u++] = srt[i];

        TreeSet<Integer>[] set = new TreeSet[u];
        int[] val = new int[n + 1];       // compressed id / pos
        tr = new int[2 * n];
        for (int i = 1; i <= n; i++) {
            val[i] = Arrays.binarySearch(srt, 0, u, a[i]);
            if (set[val[i]] == null) set[val[i]] = new TreeSet<>();
            set[val[i]].add(i);
        }
        for (int i = 1; i <= n; i++) {
            Integer pr = set[val[i]].lower(i);
            tr[n + i - 1] = pr == null ? 0 : pr;
        }
        for (int i = n - 1; i >= 1; i--)
            tr[i] = Math.max(tr[2 * i], tr[2 * i + 1]);

        for (int t = 0; t < q; t++) {
            if (ty[t] == 1) {
                int k = f1[t];
                int nv = Arrays.binarySearch(srt, 0, u, f2[t]);
                int ov = val[k];
                if (nv == ov) continue;       // no-op assignment
                TreeSet<Integer> so = set[ov];
                so.remove(k);
                Integer nx = so.higher(k);
                if (nx != null) {             // heal the old chain
                    Integer pr = so.lower(nx);
                    setPos(nx - 1, pr == null ? 0 : pr);
                }
                if (set[nv] == null) set[nv] = new TreeSet<>();
                TreeSet<Integer> sn = set[nv];
                Integer pr2 = sn.lower(k);
                setPos(k - 1, pr2 == null ? 0 : pr2);
                Integer nx2 = sn.higher(k);
                if (nx2 != null) setPos(nx2 - 1, k);
                sn.add(k);
                val[k] = nv;
            } else {
                int lo = f1[t], hi = f2[t];
                io.println(qmax(lo - 1, hi - 1) < lo ? "YES" : "NO");
            }
        }
        io.flush();
    }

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

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = q = 2·10⁵ |
|---|---|---|---|
| HashSet scan per query | `O(q·n)` boxed | `O(n)` | ~4000 s — TLE |
| Offline BIT (file 17) | — | — | invalid: updates interleave |
| prev[] + segment tree | `O((n+q) log n)` | `O(n+q)` | ~10⁷ — passes |

Each type-1 does one `TreeSet` removal, one insertion, up to four
predecessor/successor lookups and three tree updates: roughly `7 log n`
work, about `130` steps. That is the only place boxing appears, and
`2·10⁵ × 7 ≈ 1.4·10⁶` boxed operations is well inside the `10⁷/s`
budget — this is the rare case where a `TreeSet` is affordable.

---

## 7. Gotchas

- **Read the whole input before compressing.** Update values `u` are
  new values that never appear in the initial array. Compressing only
  the starting array makes `binarySearch` return a negative insertion
  point and the program indexes `set[-3]`.
- **Bail out when the new value equals the old one.** Without that
  guard you remove `k` from a set and reinsert it, and in between you
  set `prev[k]` from a set that no longer contains its own neighbour —
  corrupting the chain in a way the sample never exposes.
- **Three updates, and their order matters.** Heal the old chain
  (`prev[N] ← P`) *after* removing `k`, and compute `P'` and `N'` for
  the new value *before* inserting `k`. Doing either the other way
  round makes a position point at itself.
- **`prev` uses `0` for "none", and positions are 1-indexed.** That is
  the only reason `max(prev) < a` is a correct test: `a ≥ 1`, so an
  all-`0` window always answers `YES`.
- **No padding needed here — but do not generalise that.** Max is
  commutative, so the rotated leaf order of a size-`n` iterative tree
  is harmless. The max-subarray tree in files 15 and 16 is *not*
  commutative and does need the power-of-two padding.
- **`n = 1` is a real edge case.** Then `tr` has length `2`, the build
  loop does not execute, and node `1` is the leaf. Code that starts the
  build at `i = n - 1 = 0` must not touch `tr[0]`; the loop above stops
  at `i ≥ 1`.
- **Print `YES` / `NO` in capitals.** CSES compares the bytes.

---

## 8. Interview angle

- **The probe is "reduce a set question to a scalar question."** The
  whole problem collapses once you say `prev[i]` out loud. Interviewers
  give this to see whether you invent the back-pointer array or flail
  at segment trees over sets.
- **The expected follow-up is "now count the distinct values, not just
  detect a duplicate."** That is strictly harder with updates: no
  scalar summary works, and the honest answers are sqrt decomposition,
  an offline CDQ divide and conquer over `(time, position, prev)`, or
  a BIT of sorted lists at `O(log² n)`. Naming the jump in difficulty
  matters more than naming a structure.
- **They may ask why not a BIT.** Max has no inverse, so the Fenwick
  prefix-subtraction trick does not apply to range max. Segment tree.
- **Transfers to the "previous/next occurrence" family.** LC 1081, LC
  316, and every sliding-window-with-duplicates problem run on the same
  back-pointer idea; here it is just stored in a tree instead of
  consumed by a scan.
