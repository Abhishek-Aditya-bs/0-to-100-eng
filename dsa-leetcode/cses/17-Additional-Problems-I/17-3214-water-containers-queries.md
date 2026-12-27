# 17. Water Containers Queries

> **CSES 3214** · [Task page](https://cses.fi/problemset/task/3214)
> **Difficulty** ★★☆☆☆ · **Pattern** Bézout — gcd divides the target
> **LeetCode cousin** Water and Jug Problem (365)
> **Harness** BufferedReader is fine — 1000 lines of three integers

---

## 1. The problem

Same two containers as [16 — Water Containers
Moves](16-3213-water-containers-moves.md): A holds `a`, B holds `b`,
both start empty, and the legal moves are `FILL`, `EMPTY` and a `MOVE`
that runs until the source is empty or the target is full. Answer `n`
independent questions: can container **A** be made to hold exactly `x`?

**Input** — line 1: `n`. Then `n` lines, each `a b x`.

**Output** — `YES` or `NO` per test.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| `a, b, x` | `1 ≤ a, b, x ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input             Output
7
5 3 4             YES
1 1 1             YES
1 1 2             NO
2 2 1             NO
123 456 42        YES
1000 999 123      YES
1000 998 123      NO
```

| `a b x` | `g = gcd(a,b)` | `x ≤ a` | `g \| x` | answer |
|---|---|---|---|---|
| 5 3 4 | 1 | yes | yes | YES |
| 1 1 1 | 1 | yes | yes | YES |
| 1 1 2 | 1 | **no** | yes | NO |
| 2 2 1 | 2 | yes | **no** | NO |
| 123 456 42 | 3 | yes | yes | YES |
| 1000 999 123 | 1 | yes | yes | YES |
| 1000 998 123 | 2 | yes | **no** | NO |

---

## 2. What is really being asked

**Classify it first: this is elementary number theory, not search.**
Its neighbours live in [07 — Mathematics] — Euclid's algorithm and
Bézout's identity. The previous file solved the *constructive* version
with Dijkstra over `(A, B)` states; here `a` and `b` reach `10⁹`, so
the state graph has `10¹⁸` nodes and search is not merely slow, it is
off the table. The answer must be a closed-form predicate.

**The predicate is two conditions and both are easy to get wrong.**

```
answer is YES   ⇔   x ≤ a   and   gcd(a, b) divides x
```

**Read it as:** container A can never hold more than its own volume,
and every amount the system can produce is a whole number of `g`-sized
steps.

- `g = gcd(a, b)` — the greatest common divisor of the two volumes
- `g | x` — read "`g` divides `x`", i.e. `x % g == 0`

**The bound is `x ≤ a`, not `x ≤ a + b`.** That is the trap, and the
official sample is built to spring it: `1 1 2` has `gcd = 1` dividing
`2` and `2 ≤ a + b`, yet the answer is `NO` — because the target must
sit **inside A**, and A holds one unit. LeetCode 365 asks the same
question with the water allowed to rest in *either* jug and therefore
uses `z ≤ x + y`. Import that condition here and you fail test 3.

---

## 3. Brute force

**The honest first idea.** Reuse the previous problem: run BFS or
Dijkstra over `(A, B)` states and check whether any state with `A = x`
is reachable.

**Cost.** Time `O(ab)` per query, space `O(ab)`.

```
a = b = 10⁹  ⇒  ab = 10¹⁸ states, × 1000 queries
Java does ~10⁸ simple ops/s  ⇒  ~3·10⁵ years
memory for one dist array = 4·10¹⁸ bytes = 4 exabytes
```

**Read it as:** this is not a constant-factor problem. The state space
itself is the wrong object; the answer has to come from a property of
`a`, `b` and `x`, not from enumeration.

**Even the smart pruning fails.** Section 4 of the previous file
observed that only the *border* of the grid is reachable — about
`2(a + b)` states, which is `4·10⁹` here, times 1000 queries. Better by
a factor of `10⁹` and still hopeless. When the best structural
insight you have still leaves you `10¹²` operations short, stop
optimising the search and go looking for a theorem.

---

## 4. Optimal approach

**Direction 1 — necessity. Every reachable amount is a multiple of
`g`.** Induct on the moves. Start: `A = B = 0`, both multiples of `g`.
Now assume both are multiples of `g` and apply any move:

```
FILL A    → A = a          a is a multiple of g        ✓
FILL B    → B = b          b is a multiple of g        ✓
EMPTY A   → A = 0          0 is a multiple of g        ✓
EMPTY B   → B = 0                                      ✓
MOVE A B  → A − d, B + d   where d = min(A, b − B),
                           a difference of multiples   ✓
MOVE B A  → symmetric                                  ✓
```

**Read it as:** the set "multiples of `g`" is closed under every legal
move, so no move can ever create an amount outside it.

- `d = min(A, b − B)` — either `A` or `b − B`, each a difference of
  multiples of `g`, hence itself a multiple of `g`

And `A ≤ a` always, because a container cannot overflow. Those two
facts give `x ≤ a` and `g | x` as **necessary** conditions.

**Direction 2 — sufficiency. Every multiple of `g` in `[0, a]` is
actually reachable in A.** Here is the construction, and it is one
loop: repeatedly `FILL B`, `MOVE B A`, and `EMPTY A` whenever A fills
up. After `k` fills of B, the amount left in A is `(k·b) mod a`.

```
   a = 5, b = 3, g = 1:

   k  :   1    2    3    4    5
   k·b:   3    6    9   12   15
   A  :   3    1    4    2    0        every residue appears

   a = 4, b = 6, g = 2:

   k  :   1    2    3    4
   k·b:   6   12   18   24
   A  :   2    0    2    0        only the multiples of 2 appear
```

**Read it as:** the loop walks the residues `k·b mod a`, and a classical
fact says that walk visits exactly the multiples of `gcd(a, b)` below
`a` — nothing more, nothing less.

- `k·b mod a` — the remainder after emptying A as many times as needed
- the full set is `{0, g, 2g, …, a − g}`, which has `a/g` elements

The only multiple of `g` in `[0, a]` that this loop misses is `x = a`
itself, and a single `FILL A` handles that. So the two necessary
conditions are also **sufficient**, and the characterisation is exact.

**Why `k·b mod a` sweeps all multiples of `g`.** By Bézout there exist
integers `u, v` with `u·a + v·b = g`. Reducing mod `a` gives
`v·b ≡ g`, so some number of B-fills lands on `g`; repeating that
block `j` times lands on `j·g`. And nothing outside the multiples of
`g` can appear, by direction 1. Both inclusions, so equality.

**The algorithm.** Per query: one Euclidean gcd, two comparisons.

```
g = gcd(a, b)                       O(log min(a, b))
print (x ≤ a && x % g == 0) ? YES : NO
```

**Invariant.** At every instant of any legal move sequence, both
`A` and `B` are multiples of `g` and satisfy `0 ≤ A ≤ a`,
`0 ≤ B ≤ b`. That single sentence is the whole proof of the `NO` side.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        while (n-- > 0) {
            int a = io.nextInt();
            int b = io.nextInt();
            int x = io.nextInt();
            int g = gcd(a, b);
            // A never exceeds its own volume, and every amount
            // the system can produce is a whole number of g steps
            boolean ok = x <= a && x % g == 0;
            io.println(ok ? "YES" : "NO");
        }
        io.flush();
    }

    static int gcd(int p, int q) {     // iterative: no stack risk
        while (q != 0) {
            int t = p % q;
            p = q;
            q = t;
        }
        return p;
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time per query | Space | Verdict at a,b = 10⁹ |
|---|---|---|---|
| Dijkstra over full grid | `O(ab log ab)` | `O(ab)` | 4 EB, impossible |
| Border-only search | `O(a + b)` | `O(a + b)` | ~10¹² ops, TLE |
| gcd predicate | `O(log min(a,b))` | `O(1)` | ~0.01 s total, AC |

Euclid takes at most `≈ 1.44 · log₂(10⁹) ≈ 43` steps, so the whole
input costs about 43 000 modulo operations.

---

## 7. Gotchas

- **`x ≤ a`, never `x ≤ a + b`.** The target must sit in container A.
  The sample's third line `1 1 2` exists purely to catch the imported
  LeetCode 365 condition.
- **`x ≤ b` is irrelevant.** B's volume constrains nothing about the
  final answer; `a = 5, b = 3, x = 4` is `YES` even though `x > b`.
- **`x % g` with `g = gcd(a, b)`, not `gcd(a, x)` or `gcd(b, x)`.**
  Easy slip when typing fast under time pressure.
- **Write `gcd` iteratively.** Recursion depth here is only ~43 so it
  is safe, but the iterative form costs one extra line and removes the
  question entirely (trap 5).
- **Buffer the output.** 1000 `System.out.println` calls will not TLE,
  but the habit will on the next problem (trap 2). One
  `StringBuilder`, one flush.
- **`int` is enough and stays enough.** Values reach `10⁹`, and the
  only operations are `%` and `≤` — no products, so no overflow. The
  moment you add a `a * b`, it becomes a `long`.

---

## 8. Interview angle

- **The probe is whether you can state and prove an invariant.** The
  code is three lines; the interview is entirely "why is that right?"
  Necessity by induction over the move set, sufficiency by the
  `k·b mod a` construction. Deliver both directions and the problem is
  over.
- **The probe underneath it is scale reading.** An otherwise identical
  statement with `a, b ≤ 10⁹` is the interviewer telling you search is
  banned; notice the bound change before you design anything. The
  follow-up reverses it — "now give me the moves" is CSES 3213, back
  to a weighted state graph, because construction and decision are
  genuinely different problems here.
- **The second follow-up is three containers.** The two-jug gcd result
  does **not** extend cleanly: with three volumes the reachable set is
  still governed by `gcd(a, b, c)`, but capacity interactions make the
  "every multiple is reachable" half fail, and you are back to search.
  Knowing where a theorem stops is worth as much as knowing it.
- **Transfers to** LeetCode 365 (Water and Jug Problem — same gcd, the
  looser `z ≤ x + y` bound), 858 (Mirror Reflection — a lcm/gcd parity
  argument in a geometry costume), and every "reachable set is a
  subgroup" argument.
