# 08. Swap Round Sorting

> **CSES 1698** · [Task page](https://cses.fi/problemset/task/1698)
> **Difficulty** ★★★★★ · **Pattern** Permutation cycles, two involutions
> **LeetCode cousin** none — pure CP (group theory construction)
> **Harness** FastIO required

---

## 1. The problem

You are given a permutation of `1…n`. In one **round** you may pick any
number of **disjoint** index pairs and swap all of them simultaneously.
Sort the permutation in the minimum number of rounds, and print the
swaps you used.

**Input** — line 1: `n`. Line 2: the permutation `x₁ … xₙ`.

**Output** — first `k`, the minimum number of rounds. Then, for each
round, the number of swaps, followed by the two indices of each swap.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input           Output
5               2
5 2 1 3 4       2
                1 3
                4 5
                1
                3 5
```

Round 1 turns `5 2 1 3 4` into `1 2 5 4 3`; round 2 swaps positions
`3` and `5` and finishes. Any answer using `2` rounds is accepted.

---

## 2. What is really being asked

**This one is genuinely hard, and the difficulty is not the code.** The
code is twenty lines. The hard part is that the answer to "how many
rounds can a permutation of `2·10⁵` elements need?" is **two**, and
nothing in the statement hints at it.

**Classification first.** A round is *a set of disjoint transpositions*
— which is exactly an **involution**: a permutation `r` with
`r ∘ r = id`. Applying rounds `r₁, r₂, …, r_k` to the array and landing
on the identity means the composition of those involutions equals the
inverse of the input permutation. So the real question is:

> **How many involutions do you need to multiply to build an arbitrary
> permutation?**

**The classical answer is two.** Every permutation is the product of
two involutions — the statement in group theory is that the symmetric
group is "strongly real". The reason is visible in the cycle structure:
a single cycle is a **rotation**, and a rotation of a ring is the
composition of two **reflections**. Reflections are involutions. That
is the whole problem.

**So the answer is `0`, `1`, or `2`, and you can read it off the
cycles:** `0` if the array is already sorted, `1` if every cycle has
length `≤ 2` (the permutation is already an involution), otherwise `2`.
The work is the construction that prints the swaps.

---

## 3. Brute force

**The honest first idea** is a greedy: in every round fix as many
elements as you can. Inside a cycle `q₀ → q₁ → …` the disjoint pairs
`(q₀,q₁), (q₂,q₃), …` each send one element home, so one round fixes
`⌊L/2⌋` elements and leaves a cycle of length `⌈L/2⌉`.

**Cost.** Time `O(n log n)`, space `O(n)`, and it is **correct** — but

```
rounds = ⌈log₂ L⌉  ≈ ⌈log₂ 2·10⁵⌉ = 18
```

**Read it as:** the halving greedy spends 18 rounds where 2 suffice. It
does not TLE — it gets **Wrong Answer**, because the statement asks for
the minimum.

**The real brute force** is how you discover the truth: BFS over all
`n!` permutations for `n ≤ 7`, one round per edge. Every permutation
sits at distance `≤ 2` from the identity. That measurement is what
sends you hunting for the two-reflection construction.

---

## 4. Optimal approach

Work one cycle at a time. Collect a cycle into a local array:
`q₀ = s`, `q₁ = x[q₀]`, `q₂ = x[q₁]`, … The element sitting at `q_k` has
value `q_{k+1}`, so **it must travel to position `q_{k+1}`** — in local
indices, the cycle is "shift everything right by one".

Take `L = 5` and label the items by their destination:

```
local index   0     1     2     3     4
holds item    a     b     c     d     e
must land at  1     2     3     4     0

round 1  — reverse the block:  pair (k, L-1-k)
           0↔4   1↔3   (2 stays)
result     e     d     c     b     a

  now index j holds the old item from L-1-j,
  whose destination is (L-1-j)+1 = L-j

round 2  — pair (j, L-j)  for j = 1 .. ⌈L/2⌉-1
           1↔4   2↔3   (0 stays)
result     e     a     b     c     d
           ▲     ▲     ▲     ▲     ▲
           0     1     2     3     4   ← every item home
```

**Read it as:** reversing is one reflection; the map `j ↦ L − j` is the
other; a reflection after a reflection is a rotation, and a rotation by
one is exactly what the cycle needs.

Both maps are involutions on the local indices, so each round is a set
of **disjoint** pairs — all the statement allows.

1. Mark visited positions, walk each cycle into `cyc[0…L−1]`.
2. Round-1 pairs: `(cyc[k], cyc[L−1−k])` for `k < L−1−k`.
3. Round-2 pairs: `(cyc[j], cyc[L−j])` for `1 ≤ j < L−j`.
4. Cycles are disjoint, so pairs from different cycles never collide —
   append them all into the same two round buffers.
5. `k = 0` if round 1 is empty (identity), `1` if round 2 is empty (all
   cycles have length `≤ 2`), else `2`.

**Invariant.** After round 1 the item that started at local index `k`
sits at `L−1−k`; after round 2 it sits at `L − (L−1−k) = k+1`, its
destination. Every cycle finishes in the same two rounds, in parallel.

**Why `k` is minimal.** One round is one involution. Sorting in a single
round forces the permutation itself to be that involution, so a cycle of
length `≥ 3` makes `k = 1` impossible; the construction above achieves
`2`, so `2` is optimal whenever the array is not already an involution.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] x = new int[n + 1];
        for (int i = 1; i <= n; i++) x[i] = io.nextInt();

        boolean[] seen = new boolean[n + 1];
        int[] cyc = new int[n + 1];
        int[] r1 = new int[n + 1], r2 = new int[n + 1];
        int c1 = 0, c2 = 0;        // flat lists of index pairs

        for (int s = 1; s <= n; s++) {
            if (seen[s]) continue;
            int len = 0;
            for (int u = s; !seen[u]; u = x[u]) {
                seen[u] = true;
                cyc[len++] = u;    // item at cyc[k] -> cyc[k+1]
            }
            for (int k = 0; k < len - 1 - k; k++) {   // reflection 1
                r1[c1++] = cyc[k];
                r1[c1++] = cyc[len - 1 - k];
            }
            for (int j = 1; j < len - j; j++) {       // reflection 2
                r2[c2++] = cyc[j];
                r2[c2++] = cyc[len - j];
            }
        }

        int rounds = c1 == 0 ? 0 : (c2 == 0 ? 1 : 2);
        io.println(rounds);
        if (rounds >= 1) emit(io, r1, c1);
        if (rounds >= 2) emit(io, r2, c2);
        io.flush();
    }

    static void emit(FastIO io, int[] a, int c) {
        io.println(c / 2);
        for (int i = 0; i < c; i += 2) io.pair(a[i], a[i + 1]);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void pair(int a, int b) {
            sb.append(a).append(' ').append(b).append('\n');
        }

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
| Halving greedy | `O(n log n)` | `O(n)` | 18 rounds — **WA** |
| BFS over rounds | `O(n!·…)` | huge | lab tool only |
| Two reflections | `O(n)` | `O(n)` | `≤ 2` rounds — AC |

Output dominates: up to `n` swap lines, so one `StringBuilder` and one
flush (trap 2 in [00 — Java Toolkit](../00-Java-Toolkit.md)).

---

## 7. Gotchas

- **`k = 0` must print nothing else.** An identity input prints one
  line, `0`. Printing `0` then an empty round is a format error.
- **A fixed point is not a swap.** Local index `L/2` in round 1 (when
  `L` is odd) and local index `0` in round 2 pair with themselves; the
  loop bounds `k < L−1−k` and `j < L−j` exclude them. Emitting `i i`
  as a swap is the classic way to fail this problem.
- **Length-2 cycles belong in round 1 only.** They contribute one pair
  to round 1 and nothing to round 2, which is exactly why "all cycles
  `≤ 2`" collapses to `k = 1`.
- **Round buffers hold `n` ints, not `n` swaps.** Each round has at most
  `n/2` swaps at two ints each; forgetting the flat layout is an easy
  out-of-bounds.
- **Nothing is ever simulated.** The swaps come straight from the cycle
  decomposition, and indices stay **1-based** throughout.

---

## 8. Interview angle

- **The probe is "what is the algebraic object here?"** Saying "a round
  is an involution, and every permutation is a product of two
  involutions" is the whole interview. Follow it with the rotation =
  reflection ∘ reflection picture and you are done.
- **The expected follow-up: prove the lower bound.** One round means the
  permutation *is* an involution; show a 3-cycle that is not, and the
  bound `k ≥ 2` is immediate.
- **The nastier follow-up: one swap per round.** Then the answer is
  `n − (number of cycles)`, the minimum transposition count — a
  different formula from the same decomposition. Know both.
- Cycle-walking with a `seen[]` array transfers straight to LeetCode 765
  (Couples Holding Hands) and 41 (First Missing Positive).
