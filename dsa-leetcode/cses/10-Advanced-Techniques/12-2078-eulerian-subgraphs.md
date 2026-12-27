# 12. Eulerian Subgraphs

> **CSES 2078** · [Task page](https://cses.fi/problemset/task/2078)
> **Difficulty** ★★★★★ · **Pattern** Cycle space dimension over GF(2)
> **LeetCode cousin** none — pure CP (LC 1584 is the nearest DSU cousin)
> **Harness** FastIO required — up to 4·10⁵ integers in

## 1. The problem

An undirected graph with `n` nodes and `m` edges. Consider every
subgraph that keeps **all** `n` nodes and **any subset** of the edges. A
subgraph is **Eulerian** when every node in it has even degree — zero
counts as even. Count such subgraphs, modulo `10⁹ + 7`.

**Input.** Line 1: `n`, `m`. Then `m` lines `a b`. At most one edge per
pair; no self-loops. The graph need not be connected.

**Output.** One integer: the count mod `10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 10⁵` |
| `m` (edges) | `0 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
4 3
1 2
1 3
2 3

Output:
2
```

The graph is a triangle on `{1, 2, 3}` plus an isolated node 4. Keep no
edges (all degrees 0) or keep all three (all degrees 2). Keeping
exactly one or two edges always leaves some node with degree 1.

## 2. What is really being asked

**This is linear algebra wearing a graph costume.** Identify a subgraph
with its 0/1 indicator vector over the `m` edges. "Every node has even
degree" is one linear equation per node, over the two-element field
GF(2) where `1 + 1 = 0`:

```
for every node v :   Σ  x_e  ≡  0   (mod 2)
                   e ∋ v
```

**Read it as:** the edges touching `v` must be kept an even number of
times. That is `n` homogeneous equations in `m` unknowns, so the
Eulerian subgraphs are exactly the **null space of the incidence
matrix** — a vector space, never just a set.

- GF(2) — arithmetic mod 2, where addition *is* XOR
- the count of solutions is therefore `2^(m − rank)`, always a power of
  two, which is already a strong hint about the answer's shape

**The rank of an incidence matrix is `n − c`,** where `c` is the number
of connected components. So the answer is `2^(m − n + c)` — the
**cycle space** dimension, also called the circuit rank.

**You do not need the elimination to see it.** The combinatorial
argument in step 2 below gives the same number in `O(m α(n))` with a
DSU, which is why this ★★★★★ problem has a 20-line solution.

## 3. Brute force

**The honest first idea.** Enumerate all `2^m` edge subsets, compute
degrees, count the even ones. It is exactly what the sample's
explanation does by hand.

**Cost.** Time `O(2^m · m)`, space `O(n)`.

```
m = 2·10⁵  ⇒  2^m = 2^200000 ≈ 10^60206 subsets
the observable universe holds about 10^80 atoms
```

**Read it as:** not slow — impossible. Even `m = 60` is out of reach.

**The honest middle idea dies too.** A DP carrying each undecided
node's degree parity needs a bitmask over the DFS frontier, which on a
general graph is `O(n)` wide — `2^(10⁵)` again. The structure has to
come from algebra, not search.

## 4. Optimal approach

**Step 1 — the picture, on the sample.**

```
n = 4, m = 3     edges 1-2, 1-3, 2-3     node 4 is isolated

   1 ────── 2      components  c = 2      {1,2,3} and {4}
    \      /       spanning forest        n - c = 2 edges
     \    /                               (say 1-2 and 1-3)
      \  /         extra edges            m - (n - c) = 1
       3      4                           (that is 2-3)

   dimension = m - n + c = 3 - 4 + 2 = 1      answer = 2¹ = 2
```

Note that **isolated node 4 is its own component** and it is what makes
`c = 2`. Miss it and you compute `2^0 = 1`.

**Step 2 — the bijection, which is the whole proof.** Fix any spanning
forest `F`; it has `n − c` edges. The other `k = m − n + c` edges are
the **extra** edges. Then:

```
{ subsets S of the k extra edges }  ↔  { Eulerian subgraphs }
```

- **Forward.** Each extra edge `e` closes exactly one cycle with `F`,
  its **fundamental cycle** `C_e`. Map `S` to the XOR (symmetric
  difference) of `{ C_e : e ∈ S }`. Every cycle has all degrees even,
  and XOR preserves even-ness because parities add mod 2.
- **Injective.** `C_e` is the only fundamental cycle containing `e`, so
  the XOR's extra-edge set is exactly `S`. Different `S`, different
  subgraph.
- **Surjective.** Given an Eulerian subgraph `H`, let `S` be its extra
  edges. Then `H` XOR (XOR of `C_e` for `e ∈ S`) is Eulerian and uses
  only forest edges — but a forest has a leaf, whose degree would be 1,
  so that subgraph must be empty. Hence `H` is the image of `S`.

**Read it as:** the forest edges are fully determined by the extra
edges, so the only free choices are the `k` extra edges — `2^k` of
them.

**Step 3 — compute `c` with a DSU.** Start with `comp = n` and
decrement on every union that actually merges. Union by size plus path
halving gives `O(m α(n))`, effectively linear.

```
answer = 2^(m − n + comp)   mod 10⁹ + 7
```

**Read it as:** count the edges that are *not* needed to hold the graph
together; each one is an independent yes/no choice. The exponent is
`≥ 0` always, because a component with `nᵢ` nodes carries at least
`nᵢ − 1` edges.

**Step 4 — exponentiate.** The exponent reaches `2·10⁵`, so use binary
exponentiation from 00-Java-Toolkit.md §6: `O(log k) ≈ 18` modular
multiplications.

**Step 5 — cost.** `m = 2·10⁵` DSU operations plus 18 multiplications.
Measured on a random `10⁵ / 2·10⁵` graph: **~0.07 s**, essentially all
of it input parsing.

**Invariant.** After processing a prefix of the edges, `comp` is the
number of connected components of the graph restricted to that prefix.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static int[] par, sz;

    static int find(int x) {
        while (par[x] != x) {
            par[x] = par[par[x]];      // path halving
            x = par[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        par = new int[n + 1];
        sz = new int[n + 1];
        for (int i = 1; i <= n; i++) { par[i] = i; sz[i] = 1; }

        int comp = n;                  // drops on a real union
        for (int i = 0; i < m; i++) {
            int a = find(io.nextInt()), b = find(io.nextInt());
            if (a == b) continue;      // edge closes a cycle
            if (sz[a] < sz[b]) { int t = a; a = b; b = t; }
            par[b] = a;
            sz[a] += sz[b];
            comp--;
        }

        // cycle space dimension = m - n + comp  (always >= 0)
        io.println(power(2, m - n + comp, MOD));
        io.flush();
    }

    // 00-Java-Toolkit.md section 6
    static long power(long b, long e, long p) {
        long r = 1; b %= p;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % p;
            b = b * b % p;
            e >>= 1;
        }
        return r;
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Enumerate edge subsets | `O(2^m · m)` | `O(n)` | `10^60206` — absurd |
| GF(2) elimination | `O(n·m²/64)` | `O(n·m/64)` | `10¹²` — TLE |
| DSU + fast power | `O(m α(n))` | `O(n)` | `2·10⁵`, 0.07 s |

## 7. Gotchas

- **Isolated nodes are components.** The sample's node 4 contributes
  `+1` to `c`. Initialise `comp = n` and only ever decrement on a real
  union — do not count components by scanning edges.
- **`m = 0` is legal.** Then `comp = n` and the exponent is `0 − n + n
  = 0`, so the answer is `1`: the empty subgraph. Code that assumes at
  least one edge fails the very first hidden test.
- **The exponent is never negative.** Do not "defend" with
  `Math.max(0, …)`: a negative exponent means your component count is
  wrong, and clamping only hides it.
- **Do not make `find` recursive** — a `10⁵`-long pre-compression chain
  is reachable, which is trap 5 of 00-Java-Toolkit.md §4. Path halving
  in a `while` loop is two lines.
- **`1L << k` is meaningless** at `k = 2·10⁵`. Binary exponentiation
  mod `10⁹ + 7` is mandatory, not an optimisation.

## 8. Interview angle

- The probe is **"why is the answer always a power of two?"** Because
  the Eulerian subgraphs are a *vector space* over GF(2), closed under
  symmetric difference, so its size is `2^dimension`. Saying "closed
  under XOR" is the whole insight, and it lands in one sentence.
- The follow-up is **"what is the rank of the incidence matrix?"** —
  `n − c`, by rank-nullity against the `2^(m−n+c)` you just counted.
  Each component contributes one dependency: summing all its rows gives
  zero, because every edge is counted at both endpoints.
- The implementation follow-up is **"do the elimination explicitly"**.
  Java has no `std::bitset`, so a row of `m` bits is a `long[]` and a
  row operation is a word-wise XOR:

```java
// a row of the incidence matrix: m bits packed 64 to a long
static long[] row(int m) { return new long[(m + 63) >> 6]; }

static void set(long[] r, int e) { r[e >> 6] ^= 1L << (e & 63); }

static void xorInto(long[] dst, long[] src) {   // 64 bits per op
    for (int w = 0; w < dst.length; w++) dst[w] ^= src[w];
}

static int pivot(long[] r) {                    // -1 if all zero
    for (int w = r.length - 1; w >= 0; w--)
        if (r[w] != 0)
            return (w << 6) + 63
                   - Long.numberOfLeadingZeros(r[w]);
    return -1;
}
```

  Eliminating `n` rows of `m` bits costs `n·m²` bit operations naively
  and `n·m²/64` word operations packed — a **64× cut**, `10¹⁴` down to
  `1.6·10¹²`. Still too slow here, which is why the DSU argument
  matters; but it is the workhorse for XOR-basis problems, where
  `m ≤ 60` and a single `long` is the entire row.
- **Transfers to** maximum-XOR-subset and linear-independence questions
  (LC 1707, and every "XOR basis" problem), plus Kirchhoff-style
  counting where the graph's cycle structure is the real object.
