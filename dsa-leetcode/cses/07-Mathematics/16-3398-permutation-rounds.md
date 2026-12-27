# 16. Permutation Rounds

> **CSES 3398** · [Task page](https://cses.fi/problemset/task/3398)
> **Difficulty** ★★★★☆ · **Pattern** Cycle LCM via prime exponents
> **LeetCode cousin** Array Nesting — LC 565
> **Harness** FastIO required

## 1. The problem

Start from the sorted array `[1, 2, …, n]`. In one round, the element
at position `i` moves to position `pᵢ`, for a given permutation `p`.
Report how many rounds pass before the array is sorted again for the
first time — modulo `10⁹ + 7`, because the true count is enormous.

**Input.** First line: `n`. Second line: `p₁ p₂ … pₙ`.
**Output.** The number of rounds, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `pᵢ` | a permutation of `1…n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
5 3 2 6 4 1 8 7

Output:
4
```

The permutation splits into cycles `(1 5 4 6)`, `(2 3)`, `(7 8)` of
lengths `4, 2, 2`. Each returns home after a multiple of its own
length, so all three coincide first at `lcm(4,2,2) = 4`.

## 2. What is really being asked

**Find the order of a permutation.** A permutation decomposes uniquely
into disjoint cycles, and applying it `r` times rotates each cycle by
`r`. A cycle of length `L` is home exactly when `L | r`, so the array
is sorted when every cycle is home at once — the least common multiple
of the cycle lengths.

**The modulus is the actual problem.** On `2·10⁵` elements that LCM
can exceed **700 decimal digits** (cycles of distinct prime lengths
`2, 3, 5, 7, …` summing to `n` already reach 706). You are asked for
it mod `10⁹+7`, and a residue carries nowhere near enough information
to keep taking LCMs with.

**So it is a factorisation problem in disguise.** LCM is defined prime
by prime: take the *largest* exponent of each prime across the cycle
lengths. That definition survives the modulus, because you
exponentiate only at the very end.

## 3. Brute force

**The honest first idea.** Simulate. Apply the permutation to the
array, compare against sorted, repeat, counting rounds.

**Cost.** Time `O(rounds · n)`, space `O(n)`.

```
n = 2·10⁵  ⇒  worst-case order is a ~700-digit number of rounds
Java does ~10⁸ ops/s  ⇒  not a slow program, an impossible one
```

The "mod `10⁹+7`" in the output line is itself the warning: an answer
that fits in a machine word would not need one.

**The middling idea: a `BigInteger` running LCM.** Fold the cycle
lengths with `l = l.divide(l.gcd(x)).multiply(x)`, then `.mod(p)`.
This is *correct*, and ~2350 bits is not absurd — but it is up to
`2·10⁵` big-integer `gcd` and `multiply` calls inside a 1.00 s limit,
exactly the allocating-object hot loop `00-Java-Toolkit.md` §5 warns
about. It passes on your laptop and TLEs on test 12.

**What you must not do** is fold with `long` arithmetic and reduce mod
`p` as you go. That is not slow, it is wrong — see below.

## 4. Optimal approach

**Step 1 — find the cycles.** Walk from each unvisited index following
`i → p[i]` until you return, marking as you go.

```
index:  1  2  3  4  5  6  7  8
p:      5  3  2  6  4  1  8  7

  1 → 5 → 4 → 6 → 1      length 4
  2 → 3 → 2              length 2
  7 → 8 → 7              length 2

┌─────────────────────────────────────────────┐
│ every index is in exactly one cycle, so the │
│ lengths sum to n   (4 + 2 + 2 = 8)          │
└─────────────────────────────────────────────┘
```

That total is what makes the scan `O(n)`.

**Step 2 — why the obvious LCM fold is WRONG mod p.** The identity
`lcm(a,b) = a·b / gcd(a,b)` needs the *true* values. A three-line
counterexample, mod `7`:

```
true:     lcm(10, 4) = 20,   20 mod 7 = 6
reduced:  10 mod 7 = 3,  lcm(3, 4) = 12,  12 mod 7 = 5
```

**Read it as:** `6 ≠ 5`. Reducing destroys the divisibility structure
`gcd` reads, so the fold must finish before the modulus — and the true
value is 700 digits long. Dead end by construction.

**Step 3 — define LCM the other way.** For each prime `q`, its
exponent in the LCM is its largest exponent anywhere in the inputs:

```
lcm(L₁, …, L_m) =  Π  q ^ max( e_q(L₁), …, e_q(L_m) )
                   q
```

**Read it as:** handle each prime independently, take the maximum
exponent, then multiply the prime powers together.

- `e_q(L)` — the exponent of prime `q` in the factorisation of `L`
- the product runs over primes `q ≤ n`, since no cycle exceeds `n`

**Worked numeric example — the sample's lengths `4, 2, 2`:**

```
┌────────┬────────────────┬─────────────┐
│ length │ factorisation  │ e₂          │
├────────┼────────────────┼─────────────┤
│   4    │ 2²             │ 2           │
│   2    │ 2¹             │ 1           │
│   2    │ 2¹             │ 1           │
└────────┴────────────────┴─────────────┘
    max e₂ = 2   ⇒   lcm = 2² = 4    ✓
```

**A second example with two live primes** — lengths `6, 10, 4`:
`6 = 2·3`, `10 = 2·5`, `4 = 2²`, so `e₂ = 2, e₃ = 1, e₅ = 1` and
`lcm = 4·3·5 = 60`. Check: `60` is divisible by `6`, `10` and `4`,
while `30` is not divisible by `4` ✓.

**Step 4 — factorise cheaply.** Sieve the **smallest prime factor**
once for every value up to `n`. Then any `L ≤ n` factorises by
repeatedly dividing by `spf[L]` — `O(log L)` steps, no trial division.

**Step 5 — exponentiate last.** With `maxExp[q]` filled in,

```
answer = Π  power(q, maxExp[q], MOD)     mod 10⁹+7
```

using the binary exponentiation from `00-Java-Toolkit.md` §6. The
modulus enters only here, after every max is settled in exact
integer arithmetic.

**Invariant.** After each cycle, `maxExp[q]` holds the largest
exponent of `q` seen so far — always a true exponent, never reduced —
so the final product is exactly the LCM mod `p`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] p = new int[n + 1];
        for (int i = 1; i <= n; i++) p[i] = io.nextInt();

        // smallest prime factor for every value up to n
        int[] spf = new int[n + 1];
        for (int i = 2; i <= n; i++) {
            if (spf[i] == 0) {
                for (int j = i; j <= n; j += i) {
                    if (spf[j] == 0) spf[j] = i;
                }
            }
        }

        int[] maxExp = new int[n + 1];   // indexed by prime
        boolean[] seen = new boolean[n + 1];
        for (int s = 1; s <= n; s++) {
            if (seen[s]) continue;
            int len = 0;
            for (int u = s; !seen[u]; u = p[u]) {
                seen[u] = true;
                len++;
            }
            int x = len;                 // factorise via spf
            while (x > 1) {
                int q = spf[x];
                int e = 0;
                while (x % q == 0) { x /= q; e++; }
                if (e > maxExp[q]) maxExp[q] = e;
            }
        }

        long ans = 1;
        for (int q = 2; q <= n; q++) {
            if (maxExp[q] > 0) {
                ans = ans * power(q, maxExp[q], MOD) % MOD;
            }
        }
        io.println(ans);
        io.flush();
    }

    // ---------- toolkit section 6 helper ----------
    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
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

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Simulate rounds | `O(rounds · n)` | `O(n)` | e^1562 rounds |
| BigInteger LCM fold | `O(n · M(bits))` | `O(n)` | risky, allocates |
| Prime-exponent LCM | `O(n log log n)` | `O(n)` | ~10⁶ ops, ~30 ms |

The sieve dominates. Cycle finding is `O(n)`, factorising every cycle
length is `O(n log n)` worst case, and the final product runs over at
most `17984` primes below `2·10⁵`.

## 7. Gotchas

- **Never fold `lcm` and reduce mod `p` as you go.** The `gcd` of a
  residue is not the `gcd` of the true value — the `mod 7` example in
  §4 is a concrete wrong answer. This is the trap the problem exists
  to set.
- **Take the max exponent, not the sum.** Multiplying all cycle
  lengths gives *a* common multiple, not the least one: the sample
  would print `4·2·2 = 16` instead of `4`.
- **`n = 1` must print `1`.** `spf` is `new int[2]` and both loops
  start at `2`, so neither runs and `ans` stays `1` — correct, since
  the identity permutation is sorted after one round.
- **Index the permutation from 1.** Values are in `1…n`; a 0-based
  array without subtracting one walks off the end, and a 1-based array
  sized `n` throws on `p[n]`.
- **Walk cycles iteratively.** A recursive `follow(i)` on a single
  `2·10⁵`-long cycle blows the default JVM stack — trap 5 in
  `00-Java-Toolkit.md` §4.

## 8. Interview angle

- **What is probed:** do you know a permutation's order is the LCM of
  its cycle lengths? That is the mathematical content, and it is one
  sentence. Everything after it is engineering.
- **The follow-up:** "the answer is huge — give it mod `p`." This is
  where most candidates reach for `a*b/gcd` and lose. "LCM does not
  commute with reduction, so I take max exponents per prime" is the
  sentence they are waiting for.
- **The second follow-up:** "what is the largest possible answer for a
  given `n`?" Landau's function `g(n)`, maximised by cycle lengths
  that are distinct prime powers summing to `n` — a knapsack, and a
  good whiteboard tangent.
- **Transfers to:** LC 565 (Array Nesting) is cycle finding with no
  number theory; every "functional graph" problem reuses this
  visited-array walk verbatim.
