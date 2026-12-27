# 09. List Removals

> **CSES 1749** · [Task page](https://cses.fi/problemset/task/1749)
> **Difficulty** ★★★☆☆ · **Pattern** Fenwick order-statistics search
> **LeetCode cousin** none — pure CP. Closest machinery: Count of
> Smaller Numbers After Self (LC 315), same BIT, different question.
> **Harness** FastIO required

---

## 1. The problem

You are given a list of `n` integers. Then `n` removal positions
arrive. The `j`-th position `pⱼ` refers to the list **as it is right
now**, after the previous `j-1` removals. Remove that element and
report it.

**Input.** Line 1: `n`. Line 2: `n` integers `x₁ … xₙ`. Line 3: `n`
integers `p₁ … pₙ`.

**Output.** The `n` removed elements, in removal order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `pᵢ` | `1 ≤ pᵢ ≤ n - i + 1` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
5
2 6 1 4 2
3 1 3 1 1

Output
1 2 2 6 4
```

The list shrinks `[2,6,1,4,2] → [2,6,4,2] → [6,4,2] → [6,4] → [4] →
[]`. Note how position `3` means the value `1` the first time and the
value `2` the third time — the index is re-interpreted every step.

---

## 2. What is really being asked

**The constraint `pᵢ ≤ n - i + 1` is the whole statement.** It
guarantees the position is always legal against the *shrunken* list,
which is a loud hint that positions are dynamic. An `ArrayList.remove`
is `O(n)` per call because it memmoves the tail; that is the thing to
beat.

**Rephrase it as a counting question.** Keep every element in place
forever and give each position a live bit: `1` if still present, `0` if
removed. Then "the `p`-th element of the current list" becomes:

```
find the smallest index i with  alive[1] + … + alive[i] = p
```

**Read it as:** the `p`-th surviving element is the first index whose
running count of survivors reaches `p`.

- `alive[i] ∈ {0, 1}` — presence flag for original index `i`
- the sum is a **prefix sum over a mutating array**, which is the exact
  job description of a Fenwick tree

**So the problem is "order statistics with deletions".** Two structures
answer it in `O(log n)`: a Fenwick tree searched by binary lifting, or a
segment tree descent (problem 08's trick on a sum tree). Java has no
policy-based ordered set, so you build one of these by hand.

**What the cheaper structures cannot do.** A prefix-sum array is
static. A linked list deletes in `O(1)` but cannot *find* position `p`
without walking. A `TreeSet<Integer>` orders the survivors but cannot
tell you the rank of an element. The counting view is what unlocks it.

---

## 3. Brute force

**The honest first idea.** Put the values in an `ArrayList` and call
`list.remove(p - 1)` `n` times.

```java
for (int j = 0; j < n; j++) out(list.remove(p[j] - 1));
```

**Cost.** Time `O(n²)`, space `O(n)`.

```
each remove shifts up to n elements in System.arraycopy
n = 2·10⁵  ⇒  worst case ≈ n²/2 = 2·10¹⁰ element moves
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `ArrayList.remove` is a memmove, so always deleting
from the front makes every one of the `2·10⁵` calls copy the entire
remaining array.

- `arraycopy` is fast per byte, but `O(n)` is `O(n)` — the constant
  buys you maybe `5×`, not the `200×` you need

**The variant that is worse, not better.** Switching to `LinkedList`
makes `remove(int)` even slower: `O(n)` pointer chases with a cache
miss each, instead of one tight `arraycopy`. Say that out loud if an
interviewer offers it.

---

## 4. Optimal approach

Build a **Fenwick tree (BIT)** over positions `1..n`, every cell
initialised to `1`. `bit[i]` stores the sum of the `i & -i` array slots
ending at `i`. Here is the coverage for `n = 8`:

```
index   1    2    3    4    5    6    7    8
bit[1]  ===
bit[2]  ========
bit[3]            ===
bit[4]  ==================
bit[5]                      ===
bit[6]                      ========
bit[7]                                ===
bit[8]  ======================================
```

**Read it as:** `bit[i]` covers the half-open block of length `i & -i`
that ends at `i`, so any prefix `[1..k]` is the union of at most
`log₂n` of these blocks — one per set bit of `k`.

- `i & -i` — the lowest set bit of `i`; `12 & -12 = 4`
- `bit[4]` spans `[1,4]` because `4 & -4 = 4`; `bit[3]` spans `[3,3]`
  because `3 & -3 = 1`

**The search is a descent down the powers of two.** To find the `p`-th
surviving index, start at `pos = 0` and try to extend by the largest
power of two first. If `bit[pos + pw]` still fits under the remaining
count, jump — that block is entirely before the answer.

Trace `p = 3` on the fresh tree `bit = [_, 1, 2, 1, 4, 1]`, `n = 5`:

```
pw=4  pos+4=4  bit[4]=4 < 3 ?  no   pos stays 0, rem 3
pw=2  pos+2=2  bit[2]=2 < 3 ?  yes  pos=2, rem = 3-2 = 1
pw=1  pos+1=3  bit[3]=1 < 1 ?  no   pos stays 2
answer index = pos + 1 = 3        ->  x[3] = 1
```

**Read it as:** `pos` ends as the largest index whose prefix sum is
strictly less than `p`, so `pos + 1` is the first index that reaches
`p` — exactly the element we want.

- `rem` — how much of the count `p` is still unaccounted for
- the test is `<`, not `≤`; with `≤` you overshoot by one alive element

**The steps.**

1. Read values into `x[1..n]`. Build the all-ones BIT in `O(n)` with
   `bit[i] = i & -i` — no `n` update calls needed.
2. Let `log` be the largest power of two `≤ n`.
3. For each `p`: run the descent above to get `idx`, print `x[idx]`.
4. Delete: `for (i = idx; i <= n; i += i & -i) bit[i]--`.

**Invariant.** `bit` always represents the array `alive[1..n]`, so the
prefix sum over `[1..i]` is the number of elements still present at or
before original index `i`.

---

## 5. Java solution

**Index convention.** Everything here is **1-indexed**: `x[1..n]` and
`bit[1..n]`, with slot `0` unused. A Fenwick tree *must* be 1-indexed —
`0 & -0 = 0`, so an update loop starting at `0` never terminates. That
is the single non-negotiable indexing rule in this file.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] x = new int[n + 1];             // 1-indexed values
        for (int i = 1; i <= n; i++) x[i] = io.nextInt();

        int[] bit = new int[n + 1];
        for (int i = 1; i <= n; i++) bit[i] = i & -i;  // all ones

        int log = 1;
        while ((log << 1) <= n) log <<= 1;  // top power of two

        for (int q = 0; q < n; q++) {
            int k = io.nextInt();
            int pos = 0, rem = k;           // pos: prefix sum < k
            for (int pw = log; pw > 0; pw >>= 1) {
                int nxt = pos + pw;
                if (nxt <= n && bit[nxt] < rem) {
                    pos = nxt;
                    rem -= bit[nxt];
                }
            }
            int idx = pos + 1;              // the k-th alive index
            io.print(x[idx] + " ");
            for (int i = idx; i <= n; i += i & -i) bit[i]--;
        }
        io.println();
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void print(Object o) { sb.append(o); }
        void println()       { sb.append('\n'); }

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
| `ArrayList.remove` | `O(n²)` | `O(n)` | 200 s — TLE |
| BIT + binary search on prefix | `O(n log² n)` | `O(n)` | ~0.6 s — passes |
| **BIT + binary lifting** | `O(n log n)` | `O(n)` | ~0.1 s — clean |

The middle row is the common near-miss: binary searching the answer and
calling `prefixSum(mid)` inside it costs an extra `log n`. The lifting
descent folds the search *into* the tree walk and reuses the partial
sums it passes, which is why it is a single `log`.

---

## 7. Gotchas

- **A Fenwick tree is 1-indexed, always.** `i += i & -i` starting from
  `0` loops forever because `0 & -0 == 0`. If you keep the values
  0-indexed, convert at the boundary and nowhere else.
- **Build in `O(n)`, not `O(n log n)`.** `bit[i] = i & -i` is the
  all-ones tree by definition. Calling `add(i, 1)` `n` times also works
  but is `2·10⁵ · 18` pointless operations.
- **The descent test must be `bit[nxt] < rem`, strictly.** Using `<=`
  lands on the index *after* the target whenever the prefix sum hits
  `rem` exactly, and the bug only shows on inputs where a block sum
  equals the remaining count — not on the sample.
- **Guard `nxt <= n`.** When `n` is not a power of two the lifting
  loop walks off the end of the array on the first jump.
- **Values are `int`, counts are `int`.** Nothing sums past `n`, so no
  `long` is needed here — unusual for this section, worth noticing.
- **One line of output, one flush.** `2·10⁵` numbers through
  `System.out.println` is Trap 2 and costs more than the algorithm.

---

## 8. Interview angle

- **The probe is whether you can turn deletion into counting.** Saying
  "I will not actually remove anything — I will keep a live/dead bit
  and do order statistics" is the whole answer. Everything after it is
  standard machinery.
- **Expect "now also support insertion in the middle".** A BIT over
  fixed slots cannot grow, so you either over-allocate slots and mark
  them dead (works when the total insert count is known) or move to a
  balanced BST / treap by size. Naming that limit shows you know what a
  BIT actually is.
- **Expect "do it without the `log²`".** That is precisely the binary
  lifting descent; if you only know `prefixSum` plus binary search, say
  so honestly and then derive the lifting version on the board.
- **Transfers to LC 315 and LC 493 (Reverse Pairs)**, which use the
  same BIT with the query flipped — there you count smaller elements,
  here you locate the `k`-th survivor.
