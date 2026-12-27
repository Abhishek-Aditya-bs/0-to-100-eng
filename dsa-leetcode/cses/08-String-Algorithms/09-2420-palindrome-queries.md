# 09. Palindrome Queries

> **CSES 2420** · [Task page](https://cses.fi/problemset/task/2420)
> **Difficulty** ★★★★★ · **Pattern** Polynomial hash inside a Fenwick
> tree
> **LeetCode cousin** none — pure CP. LC 1177 looks identical but
> allows rearrangement, which makes it a parity-count problem instead
> **Harness** FastIO required

---

## 1. The problem

You hold a string of `n` lowercase letters, 1-indexed, and process `m`
operations of two kinds: overwrite one character, or ask whether the
substring `s[a…b]` is a palindrome **right now**.

**Input.** First line: `n` and `m`. Second line: the string. Then `m`
lines, each `1 k x` (set position `k` to letter `x`) or `2 a b`.

**Output.** For every type-2 operation, `YES` or `NO`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ n` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
7 5
aybabtu
2 3 5
1 3 x
2 3 5
1 5 x
2 3 5

Output
YES
NO
YES
```

`s[3…5]` starts as `bab` (YES). After `1 3 x` the string is `ayxabtu`
and the window is `xab` (NO); after `1 5 x` it is `ayxaxtu`, window
`xax` (YES).

---

## 2. What is really being asked

**A palindrome is a string that equals its own reverse.** The real
question is "are these two strings equal?", asked 2·10⁵ times on windows
that keep changing underneath you. Make equality cheap and the problem
evaporates.

**Letter counts are not enough, and that is the trap.** LC 1177 lets you
*rearrange* the window, so a parity bitmask over 26 counts answers it.
Here order matters: `aba` and `baa` have identical counts and only one
is a palindrome. Any count-based structure answers a different question.

**Name the object: a hash is a sum.** Map the window to `Σ cᵢ·Bⁱ mod p`.
Equal strings always agree; different strings almost never do. That
expression is a **sum over positions**, and "maintain a sum under point
updates" is the one-line definition of a Fenwick tree. So the design
writes itself: two Fenwick trees, one weighting position `i` by `Bⁱ`
(left to right) and one by `B^(n+1−i)` (right to left). A palindrome is
a window where both readings agree.

---

## 3. Brute force

Say it out loud: "For a type-2 query, walk two pointers in from `a` and
`b` and compare." Updates are free, queries are linear.

**Cost.** Time `O(n)` per query, `O(1)` per update, space `O(n)`.

```
n = m = 2·10⁵, every query the full string
⇒ 2·10⁵ × 2·10⁵ = 4·10¹⁰ character comparisons
Java does ~10⁸ simple ops/s ⇒ ~400 s ⇒ TLE (limit 1.00 s)
```

**The tempting wrong turn.** "Run Manacher (file 07) and read the
answer off the radii." That is `O(1)` per query — but one character
change invalidates the whole radii array, so each type-1 op costs an
`O(n)` rebuild and you land back on `4·10¹⁰`. Manacher is a *static*
structure; updates demand something mergeable, and radii do not merge.

---

## 4. Optimal approach

### 4.1 Two weight ladders

Fix the weights to the **whole string**, never to the query window:

```
 position i   1    2    3    4    5    6    7
 s            a    y    b    a    b    t    u
 fwd weight  B¹   B²   B³   B⁴   B⁵   B⁶   B⁷
 rev weight  B⁷   B⁶   B⁵   B⁴   B³   B²   B¹
```

**Read it as:** two fixed ladders of powers, one climbing and one
descending, anchored to `n` rather than to any query. That anchoring is
what keeps a point update at `O(log n)` cells instead of all of them.

- `cᵢ` — the letter at position `i`, mapped to `1…26`
- `B` — the base, a random constant (§4.4)
- tree `F` holds `cᵢ·Bⁱ`, tree `R` holds `cᵢ·B^(n+1−i)`

### 4.2 The Fenwick tree underneath

Each tree is a plain Fenwick over `n` slots holding values mod `p`:

```
 Node i owns (i − lowbit(i), i].   n = 8, coverage bars:

   1 ▌        3   ▌      5     ▌      7       ▌
   2 ▌▌       4 ▌▌▌▌     6     ▌▌     8 ▌▌▌▌▌▌▌▌

   prefix(7) = node 7 + 6 + 4       (7 → 6 → 4 → 0)
   update(5) = nodes 5, 6, 8        (5 → 6 → 8)
```

Four such trees in all: forward and reverse, each under two moduli.

### 4.3 The palindrome test, with no modular inverse

Normalise both readings so they start at exponent `0`:

```
 H_fwd(a,b) = Σ_{i=a..b} cᵢ · B^(i−a)   =  F(a,b) · B^(−a)
 H_rev(a,b) = Σ_{i=a..b} cᵢ · B^(b−i)   =  R(a,b) · B^(−(n+1−b))

 palindrome(a,b)  ⇔  H_fwd(a,b) ≡ H_rev(a,b)   (mod p)
```

**Read it as:** read the window forwards and backwards; a palindrome is
a window where both readings produce the same number.

Dividing by `B^a` would cost a modular inverse per query. Multiply both
sides by `B^(a + n+1−b)` instead and the divisions cancel:

```
 palindrome(a,b)  ⇔  F(a,b) · B^(n+1−b)  ≡  R(a,b) · B^a   (mod p)
```

**Read it as:** re-anchor both sums to a common exponent by multiplying,
never dividing. Every exponent lands in `[1, n]`, so one precomputed
power table covers the run and no `power()` call enters the query path.

**Invariant.** `F` holds `Σ cᵢ·Bⁱ` and `R` holds `Σ cᵢ·B^(n+1−i)` for
the *current* string — a type-1 op adds the signed delta
`(new − old)·B^weight` to exactly one position in each tree.

### 4.4 The modulus, the base, and why one hash loses

```
 p₁ = 1 000 000 007      p₂ = 998 244 353        both prime
 B₁, B₂ drawn uniformly at random in [200, 2²⁰] at run time
```

Comparing two windows of length `L` under one modulus asks whether a
fixed nonzero polynomial of degree `< L` in `B` vanishes mod `p`. It has
at most `L − 1` roots, so a random base collides with probability
`≤ L/p`:

```
 one modulus:     L/p ≤ 2·10⁵ / 10⁹      = 2·10⁻⁴ per query
 over m queries:  2·10⁵ × 2·10⁻⁴         ≈ 40 false YES  ⇒ WA
 two moduli:      (2·10⁻⁴)²              = 4·10⁻⁸ per query
 over m queries:  2·10⁵ × 4·10⁻⁸         ≈ 0.008         ⇒ safe
```

**Read it as:** a single 30-bit hash is *expected* to lie about forty
times within this problem's query budget. Squaring the state space with
a second independent modulus takes that below one percent.

- **Never hash mod 2⁶⁴** (plain `long` overflow) with a fixed base: the
  Thue-Morse string collides deterministically against every such hash,
  and CSES ships adversarial data for hashing problems.
- **Never hard-code the base.** Drawing `B` at run time means no
  precomputed anti-hash test can target your submission.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Random;

public class Main {

    static final int M1 = 1_000_000_007, M2 = 998_244_353;
    static int n;
    static long[] fa, fb, ra, rb;   // Fenwick: fwd/rev per modulus
    static long[] p1, p2;           // base powers per modulus

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        char[] s = io.next().toCharArray();
        Random rnd = new Random();          // base chosen at run time
        long b1 = 200 + rnd.nextInt(1 << 20);
        long b2 = 200 + rnd.nextInt(1 << 20);
        p1 = new long[n + 2];
        p2 = new long[n + 2];
        p1[0] = p2[0] = 1;
        for (int i = 1; i <= n + 1; i++) {
            p1[i] = p1[i - 1] * b1 % M1;
            p2[i] = p2[i - 1] * b2 % M2;
        }
        fa = new long[n + 1]; fb = new long[n + 1];
        ra = new long[n + 1]; rb = new long[n + 1];
        for (int i = 1; i <= n; i++) {
            long c = s[i - 1] - 'a' + 1;
            fa[i] = c * p1[i] % M1;
            fb[i] = c * p2[i] % M2;
            ra[i] = c * p1[n + 1 - i] % M1;   // reverse ladder is
            rb[i] = c * p2[n + 1 - i] % M2;   // anchored to n
        }
        build(fa, M1); build(fb, M2);
        build(ra, M1); build(rb, M2);
        while (m-- > 0) {
            int t = io.nextInt();
            if (t == 1) {
                int k = io.nextInt();
                char x = io.nextChar();   // not nextInt!
                long d = x - s[k - 1];
                if (d == 0) continue;
                s[k - 1] = x;
                upd(fa, k, d * p1[k], M1);
                upd(fb, k, d * p2[k], M2);
                upd(ra, k, d * p1[n + 1 - k], M1);
                upd(rb, k, d * p2[n + 1 - k], M2);
            } else {
                int a = io.nextInt(), b = io.nextInt();
                boolean ok = eq(fa, ra, p1, a, b, M1)
                          && eq(fb, rb, p2, a, b, M2);
                io.println(ok ? "YES" : "NO");
            }
        }
        io.flush();
    }

    // F(a,b)·B^(n+1−b)  ==  R(a,b)·B^a   (mod)
    static boolean eq(long[] f, long[] r, long[] pw,
                      int a, int b, int mod) {
        long lhs = rng(f, a, b, mod) * pw[n + 1 - b] % mod;
        long rhs = rng(r, a, b, mod) * pw[a] % mod;
        return lhs == rhs;
    }

    static void build(long[] t, int mod) {      // O(n) Fenwick build
        for (int i = 1; i <= n; i++) {
            int j = i + (i & -i);
            if (j <= n) t[j] = (t[j] + t[i]) % mod;
        }
    }

    static void upd(long[] t, int i, long v, int mod) {
        v = ((v % mod) + mod) % mod;            // delta may be < 0
        for (; i <= n; i += i & -i) t[i] = (t[i] + v) % mod;
    }

    static long rng(long[] t, int a, int b, int mod) {
        long s = 0;                             // ≤ 36 terms < 10⁹:
        for (int i = b; i > 0; i -= i & -i) s += t[i];
        for (int i = a - 1; i > 0; i -= i & -i) s -= t[i];
        s %= mod;                               // one modulo, not 36
        return s < 0 ? s + mod : s;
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
                len = in.read(buf, 0, buf.length); ptr = 0;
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
        char nextChar() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            return (char) c;
        }
        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n=m=2·10⁵ |
|---|---|---|---|
| Two-pointer compare | `O(n)` / query | `O(n)` | `4·10¹⁰`, TLE |
| Manacher, rebuilt per update | `O(n)` / update | `O(n)` | `4·10¹⁰`, TLE |
| Hash + 4 Fenwick trees | `O(log n)` / op | `O(n)` | ~0.13 s, AC |

Four `long[n+1]` trees plus two power tables is about 10 MB at the
limit — nowhere near 512 MB.

---

## 7. Gotchas

- **Anchor the reverse ladder to `n`, not to the query.** Weighting by
  `B^(b−i)` makes the weights window-dependent, so every query would
  need its own tree. `B^(n+1−i)` is fixed and the `·B^a` cross-multiply
  repairs the offset.
- **`nextInt` will eat the replacement letter.** The digit loop stops on
  `c < '0'` and `'x'` is `120`, so a dedicated `nextChar()` is required
  or the parser silently corrupts the next operation.
- **The update delta is signed.** `x - s[k-1]` can be `-25`; normalise
  with `((v % mod) + mod) % mod` — Java's `%` keeps the dividend's sign
  (00-Java-Toolkit.md §6).
- **One modulus is a wrong answer, not a risk** — see §4.4, about forty
  expected false `YES` across the query budget.
- **One modulo per prefix sum, not one per node.** A prefix touches ≤ 18
  nodes of value `< 10⁹`, so the total stays under `4·10¹⁰` in a `long`.
- **`a == b` is legal and always `YES`.** The identity handles it; if
  yours does not, the re-anchoring exponents are off by one.

---

## 8. Interview angle

- **What gets probed.** "Make substring equality `O(1)`." They want the
  words *polynomial rolling hash*, then — unprompted — the collision
  probability and the modulus. Quoting `L/p` and adding "so I use two
  moduli and a random base" is the senior answer; writing the hash with
  no mention of collisions is the junior one.
- **The follow-up.** "Make it deterministic." The honest answer is no,
  not at this complexity: Manacher and eertrees are static and no
  practical `O(log n)` deterministic update-and-query palindrome
  structure exists. This is Monte-Carlo by design; say so rather than
  inventing a structure.
- **The harder follow-up.** "Updates now assign a letter to a range."
  Swap the Fenwick for a lazy segment tree — assigning constant `c` over
  `[l, r]` has closed-form hash `c · (Bˡ + … + Bʳ)`, a geometric series
  you precompute as prefix sums of powers.
- **Transfers to.** LC 1044 (Longest Duplicate Substring), binary search
  plus rolling hash — the canonical hashing interview problem; LC 1177
  as the deliberate contrast where rearrangement makes counts enough.
