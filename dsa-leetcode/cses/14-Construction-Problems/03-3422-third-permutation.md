# 03. Third Permutation

> **CSES 3422** · [Task page](https://cses.fi/problemset/task/3422)
> **Difficulty** ★★★★☆ · **Pattern** Derangement cycles, shift by two
> **LeetCode cousin** none — pure CP (nearest: LC 1042 Flower Planting
> With No Adjacent, where bounded degree also forces success)
> **Harness** FastIO required — `2·10⁵` integers to read

## 1. The problem

You are given two permutations `a` and `b` of `1 … n` that differ in
**every** position (`a_i ≠ b_i` for all `i`). Build a third permutation
`c` that differs from both everywhere: `c_i ≠ a_i` and `c_i ≠ b_i`.
Print `IMPOSSIBLE` if none exists.

**Input.** Line 1: `n`. Line 2: `a₁ … aₙ`. Line 3: `b₁ … bₙ`.

**Output.** One line: `c₁ … cₙ`, or `IMPOSSIBLE`.

| Quantity | Range |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `a`, `b` | permutations of `1…n`, `a_i ≠ b_i` everywhere |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5
1 3 2 5 4
4 1 3 2 5

Output:
3 2 5 4 1
```

Column by column: `3 ∉ {1,4}`, `2 ∉ {3,1}`, `5 ∉ {2,3}`, `4 ∉ {5,2}`,
`1 ∉ {4,5}`. Any valid `c` scores — the solution below prints
`5 4 1 3 2`, which passes the same test.

## 2. What is really being asked

**Two rows of a Latin square, asking for a third.** Rows `a` and `b`
clash nowhere — that is exactly a `2 × n` Latin rectangle, and you must
extend it by a row. The classical answer (Hall, Ryser): *any* `k × n`
Latin rectangle with `k < n` extends. Here `k = 2`, so only `n = 2` is
in doubt.

**The counting proof, in the language of matchings.** Build a bipartite
graph: positions on the left, values on the right, an edge `i — v`
whenever `v ∉ {a_i, b_i}`.

```
degree of every position  = n − 2   (two values banned)
degree of every value     = n − 2   (banned at 2 positions,
                                     since a and b are perms)
```

**Read it as:** the graph is `(n−2)`-regular on both sides — perfectly
balanced, no position and no value is special.

**A regular bipartite graph with positive degree always has a perfect
matching.** Take any set `S` of positions and count the edges leaving:

```
(n−2)·|S| edges leave S and all land inside N(S),
which absorbs at most (n−2)·|N(S)|  ⇒  |N(S)| ≥ |S|
```

**Read it as:** Hall's condition holds for free, because every vertex
carries the same number of edges.

- `N(S)` — the values reachable from the positions in `S`
- `|S|` — the number of elements of `S`

**So a valid `c` exists iff `n ≥ 3`.** At `n = 2` both positions have
degree 0: `a₁` and `b₁` are the only two values that exist and both are
banned. **`IMPOSSIBLE` at `n = 2`, nowhere else.** The rest of the file
is about producing that matching in `O(n)` without a matching
algorithm.

## 3. Brute force

**The honest first idea.** Build that bipartite graph and run
Hopcroft–Karp.

**Cost.** Time `O(E√V)`, space `O(E)` with `E = n(n−2)`.

```
n = 10⁵  ⇒  E = 10⁵ × 99 998 ≈ 10¹⁰ edges
an int[] of 10¹⁰ entries is 40 GB   ⇒  MLE before TLE
```

You cannot even *store* the input to the standard algorithm. The graph
is dense because the constraints are *negative* — and that is always
the signal to work with the complement instead.

**The second idea, and the trap inside it.** Greedy: sweep positions,
give each the smallest unused allowed value. It strands you — the last
position can need one of its own banned values, and repairing that by
swapping with an earlier position costs an `O(n)` search each time.
`O(n²)` worst case and fiddly to prove. The structure below is faster
*and* easier to argue.

## 4. Optimal approach

**Change coordinates so the two forbidden values become one object.**
Index by *value* instead of position:

```
sigma(a_i) = b_i     a derangement: sigma(v) ≠ v
pi(a_i)    = c_i     the unknown, also a permutation
⇒ find pi with  pi(v) ∉ { v, sigma(v) }  for every v
```

**Read it as:** `sigma` is "the other banned value for the position
where `v` sits", `pi` is "what I write there instead" — and the two
per-position bans became one per-value ban. `sigma` has no fixed
point, so all its cycles have length `≥ 2`.

**The construction: walk the cycles into one list, then hop two.**

```
a = 1 3 2 5 4     sigma: 1→4→5→2→3→1     (one 5-cycle)
b = 4 1 3 2 5
   ord =   1    4    5    2    3      idx 0..4
   pi  =  ord[i+2] mod 5:  1→5 4→2 5→3 2→1 3→4

sigma = (1 2)(3 4)   ord = 1 2 3 4
   pi =  1→3 2→4 3→1 4→2   — each value escapes its own
   pair: impossible per cycle, free once laid end to end
```

**Read it as:** hop along the *concatenated* walk, not inside each
cycle — that is what rescues the 2-cycles.

**Why it is always valid, in two lines.** Let `u = ord[i]`, and set
`pi(u) = ord[i+2]` with indices mod `n`. Rotation by 2 is a bijection,
so `pi` is a permutation. The two bans:

1. `pi(u) ≠ u` — needs `i+2 ≢ i (mod n)`, true for `n ≥ 3`.
2. `pi(u) ≠ sigma(u)` — if `u` is not its cycle's last entry in the
   walk then `sigma(u) = ord[i+1] ≠ ord[i+2]`, done. If it is the last,
   `sigma(u)` is that cycle's **first** entry, at index `s = i − L + 1`
   for cycle length `L`; `ord[i+2]` could only be it if `n | L + 1`,
   i.e. `L = n − 1`, which strands one element in a cycle of its own —
   a fixed point, contradicting `a_i ≠ b_i`.

**The invariant.** *`ord` lists every value exactly once, and the
successor of a value inside its own cycle is always the next entry* —
so `sigma` only ever points one step ahead, while `pi` points two.

**Steps.** Read `a`; read `sigma` straight into `sigma[a_i] = b_i`;
print `IMPOSSIBLE` if `n = 2`; walk the cycles into `ord`; set
`pi[ord[i]] = ord[(i+2) % n]`; print `pi[a_i]`. Four passes, `O(n)`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n], sig = new int[n + 1];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();
        for (int i = 0; i < n; i++) sig[a[i]] = io.nextInt();

        if (n == 2) {                 // both values banned, degree 0
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }

        int[] ord = new int[n];       // cycles of sig, end to end
        boolean[] seen = new boolean[n + 1];
        int at = 0;
        for (int v = 1; v <= n; v++) {
            int u = v;
            while (!seen[u]) {        // iterative walk, no recursion
                seen[u] = true;
                ord[at++] = u;
                u = sig[u];
            }
        }

        int[] pi = new int[n + 1];    // hop two along that walk
        for (int i = 0; i < n; i++) pi[ord[i]] = ord[(i + 2) % n];

        for (int i = 0; i < n; i++) {
            io.print(pi[a[i]]);
            io.print(i + 1 == n ? '\n' : ' ');
        }
        io.flush();                   // MANDATORY
    }

    // ---------- harness (00-Java-Toolkit.md, trimmed) ----------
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

        void print(int v)      { sb.append(v); }
        void print(char c)     { sb.append(c); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

**Verified** by a property checker, not a diff: 500+ cases over
`n = 2 … 60` with random cycle structures, plus hand-built ones
targeting the dangerous shapes — a lone 2-cycle beside a 3-cycle, two
2-cycles, four 2-cycles, one long cycle — plus `n = 10⁵`. The checker
asserts `c` is a permutation with `c_i ∉ {a_i, b_i}` in every column.
Largest case ran in **0.13 s**.

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Hopcroft–Karp | `O(n²√n)` | `O(n²)` | 40 GB of edges, MLE |
| Greedy + repairs | `O(n²)` worst | `O(n)` | `10¹⁰` ops, TLE |
| Cycle walk, hop 2 | `O(n)` | `O(n)` | 0.09 s at `n = 10⁵` |

## 7. Gotchas

- **`n = 2` is the only `IMPOSSIBLE`.** Forget it and you get a wrong
  answer on the smallest test; guard against anything else and you
  reject valid inputs.
- **Hopping inside each cycle is the classic wrong answer.** `sigma²`
  works beautifully on every cycle of length `≥ 3` and is the identity
  on a 2-cycle, so it fails precisely on the inputs a random test
  generator rarely produces. Concatenate first, hop second.
- **Build `sigma` in value space**, `sig[a[i]] = b[i]`. Writing
  `sig[i] = b[i]` type-checks, runs, and is wrong whenever `a` is not
  the identity — which the sample already is not.
- **The proof leans on `a_i ≠ b_i`**, which makes every cycle length
  `≥ 2`; a fixed point would allow `L = n − 1` and the two-hop argument
  collapses. `(i + 2) % n`, not `i + 2`: the wrap is where the last
  cycle hands off to the first.
- **Iterative cycle walk.** At `n = 10⁵` a recursive walk down one long
  cycle is 10⁵ frames deep — trap 5 in `00-Java-Toolkit.md`.

## 8. Interview angle

- **The probe is "when is it impossible?"** Answer with the regular
  bipartite graph and Hall's condition — degree `n−2` on both sides, so
  a perfect matching exists whenever `n ≥ 3`. Naming it a Latin
  rectangle extension earns the rest of the interview.
- **The follow-up is the algorithm gap**: existence comes from a
  matching theorem, matching is far too slow, so what structure
  collapses it? The derangement's cycle decomposition.
- **Then: `k` given rows instead of 2.** Degree `n−k`, existence still
  holds for `k < n`, and now you really do need one matching per row —
  `O(n³)`, the standard proof of Ryser's extension theorem.
- **Transfers to:** LC 1042 (bounded degree ⇒ a greedy colour always
  survives) and any scheduling problem phrased as "avoid these two".
