# 04. Concert Tickets

> **CSES 1091** · [Task page](https://cses.fi/problemset/task/1091)
> **Difficulty** ★★★☆☆ · **Pattern** Multiset predecessor query
> **LeetCode cousin** Contains Duplicate III (LC 220) — same
> `TreeSet` floor/ceiling machinery under a different question
> **Harness** FastIO required

---

## 1. The problem

There are `n` tickets with fixed prices and `m` customers who arrive
**in the given order**. Customer `i` names a maximum price `tᵢ` and
buys the **most expensive remaining ticket costing at most `tᵢ`**. If
no remaining ticket is that cheap, they buy nothing. A ticket sells
at most once.

**Input.** Line 1: `n`, `m`. Line 2: the `n` prices `h₁ … hₙ`.
Line 3: the `m` maximums `t₁ … tₘ`.

**Output.** `m` lines — the price each customer paid, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `hᵢ`, `tᵢ` | `1 ≤ hᵢ, tᵢ ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
5 3 7 8 5
4 8 3

Output
3
8
-1
```

Prices are `{3, 5, 5, 7, 8}`. Customer `4` takes `3` (the only ticket
at most `4`). Customer `8` takes `8`. Customer `3` finds nothing at
most `3` left — the `3` is gone — so `-1`.

---

## 2. What is really being asked

**Strip the story and one operation remains: "give me the largest
element ≤ t, and delete it".** That is a *predecessor query with
deletion* on a multiset. Name it that way and the data structure
picks itself.

**Why plain sorting is not enough.** Sorting answers "largest price
≤ t" in `O(log n)` by binary search — but only against a static array.
Here every customer mutates the set, so a binary search index found
now is stale one sale later. You need a structure that stays sorted
*under deletion*, which is a balanced BST: `TreeMap` in Java,
`std::multiset` in C++, `SortedList` in Python.

**Multi**set, not set. Prices repeat — the sample has two tickets at
`5`. A `TreeSet<Integer>` silently merges them and you undersell.
Java has no multiset, so the standard move is
`TreeMap<price, count>`: decrement the count, remove the key only
when it hits zero.

**Order matters, so do not sort the customers.** They must be served
in input order — this is an online problem. That is exactly why
greedy-plus-two-pointers, the workhorse of this section, does not
apply here and a dynamic structure does.

---

## 3. Brute force

**The honest first idea, said out loud.** "Keep a `boolean[] sold`.
For each customer, scan all `n` tickets, remember the best unsold one
priced at most `t`, sell it."

**Cost.** Time `O(n · m)`, space `O(n)`.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ operations
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

It is correct — purely a speed trap, not a wrong-answer trap.

**The tempting half-fix also fails.** "Sort the prices once, then
binary search." The first customer is served in `O(log n)`, and then
the array has a hole in it. Patching the hole by shifting elements
costs `O(n)` per sale and puts you right back at `O(n·m)`.

---

## 4. Optimal approach

Hold the tickets in a `TreeMap<Integer, Integer>` from price to how
many tickets carry that price. Each customer is one `floorKey` and
one decrement.

```
 multiset      3:1   5:2   7:1   8:1

 t = 4   floorKey(4) = 3   → sell 3, count 1→0, drop key
         3:—   5:2   7:1   8:1

 t = 8   floorKey(8) = 8   → sell 8, count 1→0, drop key
               5:2   7:1   8:—

 t = 3   floorKey(3) = null                     → print -1
               5:2   7:1
```

**`floorKey(t)` is the whole algorithm**: it returns the greatest key
`≤ t`, or `null` when every key exceeds `t`. That is exactly "the
most expensive ticket this customer can afford".

**The steps.**

1. Insert every price: `shop.merge(h, 1, Integer::sum)`.
2. For each `t` in order, `Integer price = shop.floorKey(t)`.
3. `null` → append `-1`. Otherwise append `price`, then decrement its
   count and `remove` the key when the count reaches zero.
4. One `flush()` at the end — never `println` inside the loop.

**Invariant.** Before serving customer `i`, the map's keys are exactly
the distinct prices of the still-unsold tickets and each value is that
price's remaining multiplicity — so `floorKey` can never return a
ticket that was already sold.

**Is the greedy right?** Yes, but there is nothing to prove: the
statement *defines* the customer's choice as "the most expensive
affordable ticket". This problem is a data-structure exercise wearing
a greedy's clothes — worth saying out loud, because recognising which
of the two you are in front of is half of this section.

**The primitive-array variant.** `TreeMap` boxes every key. If that
ever matters, sort the prices, binary-search the rightmost index with
`h[idx] ≤ t`, and keep a union-find "previous still-available index"
pointer over the sorted array:

```java
// find(j) = rightmost unsold index <= j, or -1
// iterative + path compression: no recursion (trap 5)
static int find(int[] par, int j) {
    int r = j;
    while (r >= 0 && par[r] != r) r = par[r];
    while (j >= 0 && par[j] != j) {
        int nx = par[j]; par[j] = r; j = nx;
    }
    return r;
}
// par[i] = i initially;  after selling i:  par[i] = i - 1;
```

Same answers, `O((n + m) α)` after the sort, zero boxing. `α` is the
inverse Ackermann function — below `5` for any input that fits in
memory, so treat it as a constant.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.TreeMap;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        // price -> how many unsold tickets carry that price
        TreeMap<Integer, Integer> shop = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            shop.merge(io.nextInt(), 1, Integer::sum);
        }

        for (int i = 0; i < m; i++) {
            int t = io.nextInt();
            // Integer, not int: floorKey may return null
            Integer price = shop.floorKey(t);
            if (price == null) {
                io.println(-1);
            } else {
                io.println(price);
                int left = shop.get(price) - 1;
                if (left == 0) shop.remove(price);
                else shop.put(price, left);
            }
        }

        io.flush();     // one syscall for all m lines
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Scan per customer | `O(n·m)` | `O(n)` | TLE (~400 s) |
| Sort + shift on sale | `O(n·m)` | `O(n)` | TLE |
| `TreeMap` multiset | `O((n+m) log n)` | `O(n)` boxed | **Accepted** |
| Sort + union-find | `O((n+m) α)` | `O(n)` | Accepted, fastest |

---

## 7. Gotchas

- **`int price = shop.floorKey(t)` throws `NullPointerException`.**
  Auto-unboxing a `null` `Integer` is the single most common failure
  on this problem. Declare it `Integer` and null-check.
- **Use a multiset, not a set.** Duplicate prices are normal — the
  sample has two `5`s. `TreeSet` loses one of them and you print `-1`
  where a ticket existed.
- **`floorKey`, not `lowerKey`.** The customer pays *up to* `tᵢ`, so
  the bound is `≤`. `lowerKey` is `<` and fails whenever a ticket is
  priced exactly at the customer's maximum.
- **Remove the key only when the count hits zero.** Calling `remove`
  on the first sale of a duplicated price destroys the rest.
- **`m` lines of `println` would TLE on their own.** Accumulate in the
  `StringBuilder` and flush once — toolkit trap 2, and at
  `m = 2·10⁵` it is decisive.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can name the operation.
  Say "predecessor query with deletion on a multiset" and the
  structure is implied; describe it as "find the biggest one that
  fits" and you will be asked to re-derive it under pressure.
- **The follow-up they ask next.** "Why not a heap?" Because a max-
  heap gives you the global maximum, not the maximum *below a bound*,
  and it cannot delete an arbitrary interior element. That contrast
  is the cleanest way to show you pick structures by their operation
  set rather than by habit.
- **The harder follow-up.** "Also report how many tickets are cheaper
  than `t`." `TreeMap` cannot rank in `O(log n)`; that needs an
  order-statistic tree or a Fenwick tree over compressed prices —
  where this problem meets section 05, Range Queries.
- **Where the pattern transfers.** `TreeMap.floorKey` / `ceilingKey`
  drives LC 220 (Contains Duplicate III), LC 981 (Time Based
  Key-Value Store), LC 729 (My Calendar I) and LC 715 (Range Module).
