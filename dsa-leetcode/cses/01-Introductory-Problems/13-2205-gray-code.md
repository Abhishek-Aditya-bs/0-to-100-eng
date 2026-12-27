# 13. Gray Code

> **CSES 2205** · [Task page](https://cses.fi/problemset/task/2205)
> **Difficulty** ★★☆☆☆ · **Pattern** Reflected binary code, XOR shift
> **LeetCode cousin** Gray Code — LC 89
> **Harness** BufferedReader is fine

## 1. The problem

Print all `2ⁿ` bit strings of length `n`, ordered so that any two
consecutive strings differ in exactly one position. Such an ordering
is called a Gray code. Any valid ordering is accepted.

**Input.** One line with the integer `n`.

**Output.** `2ⁿ` lines, each an `n`-character bit string, consecutive
lines differing in exactly one bit.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 16` |
| Output lines | up to `2¹⁶ = 65 536` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
2

Output:
00
01
11
10
```

`00 → 01` flips the last bit, `01 → 11` flips the first, `11 → 10`
flips the last again. All four 2-bit strings appear exactly once.

## 2. What is really being asked

**This is a walk on a hypercube.** Each bit string is a vertex of the
`n`-dimensional cube, with an edge wherever two vertices differ in one
bit. "Consecutive strings differ in one bit" means consecutive
vertices are adjacent — so the output is a **Hamiltonian path**.

**Stated that way it sounds hard; it is not.** Hamiltonian path is
NP-complete in general, but the hypercube has enough structure that an
explicit path is easy to write down. The problem tests whether you
know the construction, not whether you can search.

**And the construction has a one-line closed form.** The `k`-th string
of the reflected Gray code is `k XOR (k >> 1)`. Section 4 derives that
from the recursion rather than asking you to memorise it: the
derivation is a three-line XOR argument you can rebuild at a
whiteboard, and the formula alone is not.

## 3. Brute force

**The honest first idea.** Treat it as what it literally is: search
the hypercube for a Hamiltonian path. Start at `000…0`, keep a
`visited` bitmask over `2ⁿ` vertices, and backtrack over the `n`
neighbours of the current vertex.

**Cost.** Time `O(nᴺ)` in the worst case where `N = 2ⁿ` is the number
of vertices; space `O(2ⁿ)` for the visited set plus the path.

```
n = 16  ⇒  N = 65 536 vertices, branching factor 16
        ⇒  worst case ~16^65536 — not a number, a joke
Java does ~10⁸ simple ops/s  ⇒  TLE (limit 1.00 s)
```

Backtracking does find *a* path fast, because the cube is so richly
connected — but the runtime is unbounded. Mention it, do not submit.

**The recursive construction is not brute force — it is a correct
intended solution.** Building `G(n)` from `G(n−1)` by reflection
(section 4) costs `O(n · 2ⁿ)` and passes comfortably. Be honest:
**here the closed form is a simplification, not a rescue.** Nothing
about `n ≤ 16` forces it — you prefer it because it is four lines and
`O(1)` extra memory.

## 4. Optimal approach

**The reflection recursion — where the code comes from.** Take the
list for `n − 1`. Write it out, prefix every entry with `0`. Then
write the *same list reversed*, prefix every entry with `1`. Glue.

```
      G(1)          G(2)                 G(3)
      ────          ──────               ───────
       0            0|0                  0|00
       1            0|1                  0|01
                    ──────  mirror       0|11
                    1|1                  0|10
                    1|0                  ───────  mirror
                                         1|10
                                         1|11
                                         1|01
                                         1|00
```

**Why every adjacent pair differs in one bit:**

1. Inside the top half the prefix is fixed at `0`, and the suffixes
   are `G(n−1)`, which is one-bit-adjacent by induction.
2. Inside the bottom half the prefix is fixed at `1` and the suffixes
   are `G(n−1)` reversed — reversing a path is still a path.
3. **At the seam**, the last top entry is `0` + `last of G(n−1)` and
   the first bottom entry is `1` + the same suffix, so exactly the new
   leading bit changes. That is the point of reflecting, not
   repeating.

**The closed form, derived.** Define `g(k) = k XOR (k >> 1)`. Take any
`k` and look at `k` and `k + 1`. If `k` ends in exactly `t` ones:

```
k     = … p 0 1 1 … 1     (t trailing ones)
k + 1 = … p 1 0 0 … 0
k XOR (k+1) = 0 … 0 1 1 … 1   = 2^(t+1) − 1   ← call this m
```

**Read it as:** incrementing flips the trailing run of ones and the
zero above it, and nothing else.

- `t` — the length of the trailing run of `1` bits in `k`
- `m` — the mask of bits that changed, a block of `t + 1` ones

Now use the fact that right shift distributes over XOR for
non-negative values, `(a XOR b) >> 1 = (a >> 1) XOR (b >> 1)`:

```
g(k) XOR g(k+1)
  = (k XOR (k>>1)) XOR ((k+1) XOR ((k+1)>>1))
  = (k XOR (k+1)) XOR ((k XOR (k+1)) >> 1)
  = m XOR (m >> 1)
  = (2^(t+1) − 1) XOR (2^t − 1)
  = 2^t                       ← exactly one bit
```

**Read it as:** consecutive Gray codes differ in exactly one bit —
bit number `t`, the count of trailing ones in the index.

**Worked table — `n = 3`:**

```
┌───┬────────┬───────────┬───────────┬────────┐
│ k │ k bits │ k >> 1    │ g = XOR   │ output │
├───┼────────┼───────────┼───────────┼────────┤
│ 0 │ 000    │ 000       │ 000       │ 000    │
│ 1 │ 001    │ 000       │ 001       │ 001    │
│ 2 │ 010    │ 001       │ 011       │ 011    │
│ 3 │ 011    │ 001       │ 010       │ 010    │
│ 4 │ 100    │ 010       │ 110       │ 110    │
│ 5 │ 101    │ 010       │ 111       │ 111    │
│ 6 │ 110    │ 011       │ 101       │ 101    │
│ 7 │ 111    │ 011       │ 100       │ 100    │
└───┴────────┴───────────┴───────────┴────────┘
```

Every `g` is distinct and each row differs from the one above in one
position. For `n = 2` the first four rows, truncated to two bits, give
`00 01 11 10` — exactly the sample.

**Why all `2ⁿ` strings appear.** `g` is invertible — recover `k` by
XOR-ing successive shifts, `k = g ^ (g>>1) ^ (g>>2) ^ …` — and an
invertible map on a finite set is a bijection.

**The steps.**

1. Read `n`; set `total = 1 << n`.
2. For `k` in `0 … total − 1`, compute `g = k ^ (k >> 1)`.
3. Render `g` as `n` characters, most significant bit first, into one
   `StringBuilder`; print it once at the end.

**Invariant.** After row `k`, every string printed is distinct, and
row `k` differs from row `k − 1` in exactly the bit indexed by the
number of trailing ones in `k − 1`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int total = 1 << n;
        StringBuilder sb = new StringBuilder(total * (n + 1));
        char[] row = new char[n];

        for (int k = 0; k < total; k++) {
            int g = k ^ (k >> 1);           // reflected Gray code
            for (int b = 0; b < n; b++) {
                // b = 0 is the most significant bit
                int bit = (g >> (n - 1 - b)) & 1;
                row[b] = bit == 1 ? '1' : '0';
            }
            sb.append(row).append('\n');
        }
        System.out.print(sb);               // one syscall
    }
}
```

The `StringBuilder` is pre-sized to `2ⁿ · (n + 1)` characters — about
1.1 MB at `n = 16` — so it never reallocates.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 16 |
|---|---|---|---|
| Hamiltonian backtracking | `O(n^2ⁿ)` worst | `O(2ⁿ)` | Unbounded, unsafe |
| Reflection recursion | `O(n · 2ⁿ)` | `O(n · 2ⁿ)` | Passes, more code |
| `k ^ (k >> 1)` | `O(n · 2ⁿ)` | `O(1)` extra | ~10⁶ ops, passes |

The `O(n · 2ⁿ)` is unavoidable: that is the size of the output.

## 7. Gotchas

- **Leading zeros are mandatory.** `Integer.toBinaryString(3)` gives
  `"11"`, not `"0011"`. Pad to exactly `n` characters or every line
  past the first few is a wrong answer.
- **`println` per line is a TLE risk.** `65 536` lines through
  `System.out.println` is `65 536` flushes. Build one
  `StringBuilder`, print once — trap #2 in `00-Java-Toolkit.md §4`.
- **`n = 1` must print two lines, `0` and `1`.** Loops assuming
  `n ≥ 2`, or special-casing the seam, break here.
- **`1 << n` is safe at `n = 16` but the habit is not.** `1 << 31` is
  negative and `1 << 32` is `1`: Java masks `int` shift counts to 5
  bits. If a variant raises `n`, switch to `1L << n` immediately.
- **Bit order matters for readability, not correctness.** Emitting
  the least significant bit first is also a valid Gray code and CSES
  accepts it — but matching the sample makes debugging far easier.

## 8. Interview angle

- **What is probed:** can you name the object? "This is a Hamiltonian
  path on the hypercube, and the reflected binary code is the standard
  one" reframes the problem in a sentence.
- **The follow-up:** "prove `k ^ (k >> 1)` works." The three-line XOR
  argument in section 4 is the answer, and it is the reason to derive
  the formula rather than memorise it.
- **The second follow-up:** "given a Gray code string, what is its
  index?" The inverse map, prefix XOR of the shifts — and the reason
  rotary encoders use Gray codes: a misread mid-transition is off by
  at most one.
- **Transfers to:** LC 89 (Gray Code), LC 1238 (Circular Permutation
  in Binary Representation, which is the same code rotated to start
  at a given value), and subset-enumeration tricks where visiting
  subsets in Gray order makes each step an `O(1)` update.
