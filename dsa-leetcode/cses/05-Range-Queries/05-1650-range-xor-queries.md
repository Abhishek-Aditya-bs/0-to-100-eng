# 05. Range Xor Queries

> **CSES 1650** · [Task page](https://cses.fi/problemset/task/1650)
> **Difficulty** ★★☆☆☆ · **Pattern** Prefix XOR, self-inverse group
> **LeetCode cousin** XOR Queries of a Subarray (LC 1310) — the
> identical problem, identical solution
> **Harness** FastIO required

---

## 1. The problem

A fixed array of `n` integers and `q` queries. Each query names a
range `[a, b]` and asks for the bitwise XOR of every value inside it.
Nothing is ever updated.

**Input.** First line: `n` and `q`. Second line: `x₁ … xₙ`. Then `q`
lines, each with `a` and `b`.

**Output.** One line per query: `xₐ ⊕ xₐ₊₁ ⊕ … ⊕ x_b`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` (1-indexed, inclusive) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

`⊕` is bitwise XOR: `1` in a bit position when the two operands differ
there, `0` when they agree.

**Example.**

```
Input
8 4
3 2 4 5 1 1 5 3
2 4
5 6
1 8
3 3

Output
3
0
6
4
```

Query `2 4` is `2 ⊕ 4 ⊕ 5 = 3`. Query `5 6` is `1 ⊕ 1 = 0` — equal
values annihilate, which is the property the whole solution rests on.

---

## 2. What is really being asked

**This is problem 01 with a different operator, and the same trick
works — but for a subtly different reason.** Prefix sums needed
addition to have an inverse. XOR has one too, and it is the sharpest
possible kind: **every value is its own inverse**, `v ⊕ v = 0`.

**So "subtracting the prefix" is just XOR-ing it again.** Where
problem 01 wrote `pre[b] - pre[a-1]`, this problem writes
`pre[b] ⊕ pre[a-1]`. The leading part `x₁ … x_{a-1}` appears in both
operands and cancels itself out, leaving exactly `xₐ … x_b`.

**The real lesson is the classification.** Four operators, two
properties, and the property decides the structure:

| Operator | Invertible | Idempotent | Static structure |
|---|---|---|---|
| `+` | yes | no | prefix sums |
| `⊕` | yes (self) | no | prefix XOR |
| `min` | no | yes | sparse table |
| `gcd` | no | yes | sparse table |

**Read the "no" columns carefully.** XOR is *not* idempotent —
`v ⊕ v = 0`, not `v` — so a sparse table is wrong here: the overlap
between its two blocks would cancel instead of being absorbed.
Minimum is not invertible, so prefixes are wrong there. Each operator
gets exactly the structure its algebra permits.

---

## 3. Brute force

**The honest first idea.** XOR the elements from `a` to `b` per query.

**Cost.** Time `O(n·q)`, space `O(n)`.

```
worst range length = n     = 2·10⁵
queries            = q     = 2·10⁵
total XOR ops      = n · q = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** XOR is a single machine instruction, as cheap as the
addition in problem 01, and it makes no difference at all — the
algorithm is off by 2.5 orders of magnitude, not the constant.

**The instructive wrong turn** is reaching for a sparse table because
this is "a range aggregate with no updates". It compiles, it runs in
`O(1)` per query, and it is wrong. On the query `1 8`, the two
length-`8` blocks are identical, so their XOR is `0` instead of `6`.
Idempotence, not staticness, is what a sparse table requires.

---

## 4. Optimal approach

Build `pre[i] = x₁ ⊕ x₂ ⊕ … ⊕ xᵢ`, with `pre[0] = 0` because `0` is
the identity of XOR.

```
i     :   0    1    2    3    4    5    6    7    8
x     :   -    3    2    4    5    1    1    5    3
pre   :   0    3    1    5    0    1    0    5    6
                    ^         ^
                 pre[1]     pre[4]
      xor(2..4) = pre[4] ⊕ pre[1] = 0 ⊕ 3 = 3
```

**Read it as:** `pre` is shifted one slot right of `x` so `pre[0] = 0`
is the empty prefix, and a range is the long prefix XOR-ed with the
short one — the same picture as problem 01 with `-` replaced by `⊕`.

- `pre[0] = 0` — the identity, which removes the `a = 1` special case
- `pre[i]` — XOR of `x₁ … xᵢ`, inclusive, 1-indexed

**Why the cancellation is exact, bit by bit.**

```
   x1 = 3 = 011          pre[1] = 011
   x2 = 2 = 010          pre[4] = 000
   x3 = 4 = 100
   x4 = 5 = 101          pre[4] ⊕ pre[1] = 011 = 3
                         and  x2 ⊕ x3 ⊕ x4 = 3  ✓
```

**Read it as:** `pre[4]` contains `x₁` once and `pre[1]` contains `x₁`
once, so XOR-ing them makes `x₁` appear twice and vanish; every bit
position is an independent parity count, and two occurrences are even.

- each bit of `pre[i]` is the **parity** of how many of `x₁ … xᵢ` have
  that bit set — XOR is addition modulo 2, done 30 lanes at a time

**The steps.**

1. Allocate `int[] pre = new int[n + 1]`; `pre[0] = 0`.
2. For `i = 1 … n`, set `pre[i] = pre[i-1] ^ xᵢ`.
3. Per query `(a, b)`, print `pre[b] ^ pre[a-1]`.
4. One `StringBuilder`, one flush.

**Invariant.** After step `i`, `pre[j]` is the exact XOR of `x₁ … x_j`
for every `j ≤ i`, and `pre` is never written again.

**Indexing convention.** Input and `pre` are both **1-indexed**, with
`pre[0]` as the identity sentinel. No conversion anywhere: the query's
`a` and `b` go straight into `pre[b] ^ pre[a - 1]`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // 1-indexed: pre[0] = 0 is XOR's identity element,
        // pre[i] = x1 ^ ... ^ xi. int is enough: no growth.
        int[] pre = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            pre[i] = pre[i - 1] ^ io.nextInt();
        }

        while (q-- > 0) {
            int a = io.nextInt(), b = io.nextInt();
            io.println(pre[b] ^ pre[a - 1]);   // both 1-indexed
        }
        io.flush();
    }

    // ---------- harness, from 00-Java-Toolkit.md ----------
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan per query | `O(n·q)` | `O(n)` | **TLE**, ~400 s |
| Sparse table | `O(n log n + q)` | `O(n log n)` | **Wrong** — overlap |
| Prefix XOR | `O(n + q)` | `O(n)` | **Accepted**, easily |
| Fenwick tree (XOR) | `O((n+q) log n)` | `O(n)` | Passes, pointless |

The Fenwick row is not a joke: a BIT storing XOR instead of sums is a
correct structure and is what you would build if updates appeared.

---

## 7. Gotchas

- **`int` is correct here — do not reflexively use `long`.** Problem
  01 needed `long` because sums grow; XOR never produces a bit above
  the widest input, so values stay under `2³⁰`. Writing `long` is
  harmless but signals you did not think about why.
- **`^` in Java is XOR, not exponentiation.** It also binds *looser*
  than `==` and `+`, so `pre[b] ^ pre[a-1]` is fine standing alone
  but `x ^ y == z` parses as `x ^ (y == z)` and will not compile.
  Parenthesise whenever XOR meets another operator.
- **`pre[a - 1]`, never `pre[a]`.** Same off-by-one as problem 01.
  Check `a = b = 3` on the sample: `pre[3] ^ pre[2] = 5 ^ 1 = 4`,
  which is `x₃`. If you get `5`, you XOR-ed the wrong prefix.
- **A sparse table is the wrong structure.** Its two blocks overlap,
  and under XOR an overlap cancels rather than being absorbed. This
  is the cleanest counterexample to "static range query means sparse
  table" that you will meet.
- **Allocate `n + 1` slots.** `pre[0]` must exist so that `a = 1`
  reads the identity instead of running off the array.
- **FastIO and a single flush.** `4·10⁵` reads and `2·10⁵` writes —
  traps 1 and 2 in `00-Java-Toolkit.md` are fatal here on their own.

---

## 8. Interview angle

- **What the interviewer probes.** Whether "XOR" makes you say
  "self-inverse" within a second. Almost every XOR interview problem
  — missing number, single number, subarray parity — reduces to
  `v ⊕ v = 0` plus `v ⊕ 0 = v`. Name the two laws and the rest
  follows.
- **The follow-up they ask next.** "Count the subarrays whose XOR is
  `k`." Sweep the prefix XORs and, at each `i`, count how many earlier
  prefixes equal `pre[i] ⊕ k` using a hash map — the XOR twin of
  Subarray Sum Equals K (LC 560), `O(n)`.
- **The structural follow-up.** "Now values can be updated." A
  Fenwick tree storing XOR works unchanged, because XOR is invertible
  exactly like addition: `add` becomes `tree[i] ^= delta` where
  `delta = old ^ new`. That is problem 03 with one operator swapped.
- **Where the pattern transfers.** LC 1310 is this problem verbatim;
  LC 421 (Maximum XOR of Two Numbers) moves the same prefix idea into
  a binary trie, which is the natural next structure to learn once
  prefix XOR feels obvious.
