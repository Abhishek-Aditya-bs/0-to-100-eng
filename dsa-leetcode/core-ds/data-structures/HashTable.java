/*
 * PROBLEM:
 *   A hash table maps keys to values with O(1) average lookup, insert, and delete
 *   by hashing keys into buckets; collisions are resolved by separate chaining.
 *
 * APPROACH:
 *   - An array of bucket lists; index = (hash(key) & 0x7fffffff) % capacity.
 *   - put scans the key's bucket: update on match, else append a new entry.
 *   - get/remove hash to the bucket and scan its short chain.
 *   - Track size; when load factor (size/capacity) exceeds 0.75, resize() doubles
 *     capacity and rehashes every entry into the new buckets.
 *
 * COMPLEXITY:
 *   put/get/remove: O(1) average, O(n) worst (all in one chain). Space: O(n).
 */
import java.util.LinkedList;

public class HashTable<K, V> {
    private static class Entry<K, V> {
        K key; V value;
        Entry(K key, V value) { this.key = key; this.value = value; }
    }

    private LinkedList<Entry<K, V>>[] buckets;
    private int size;
    private static final double LOAD_FACTOR = 0.75;

    @SuppressWarnings("unchecked")
    public HashTable() {
        buckets = new LinkedList[8];
    }

    public int size() { return size; }

    private int indexFor(K key, int capacity) {
        return (key.hashCode() & 0x7fffffff) % capacity;
    }

    public void put(K key, V value) {
        int idx = indexFor(key, buckets.length);
        if (buckets[idx] == null) buckets[idx] = new LinkedList<>();
        for (Entry<K, V> e : buckets[idx]) {
            if (e.key.equals(key)) { e.value = value; return; } // update
        }
        buckets[idx].add(new Entry<>(key, value));
        size++;
        if ((double) size / buckets.length > LOAD_FACTOR) resize();
    }

    public V get(K key) {
        int idx = indexFor(key, buckets.length);
        if (buckets[idx] != null)
            for (Entry<K, V> e : buckets[idx])
                if (e.key.equals(key)) return e.value;
        return null;
    }

    public boolean remove(K key) {
        int idx = indexFor(key, buckets.length);
        if (buckets[idx] == null) return false;
        for (Entry<K, V> e : buckets[idx]) {
            if (e.key.equals(key)) {
                buckets[idx].remove(e);
                size--;
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private void resize() {
        LinkedList<Entry<K, V>>[] old = buckets;
        buckets = new LinkedList[old.length * 2];
        for (LinkedList<Entry<K, V>> bucket : old) {
            if (bucket == null) continue;
            for (Entry<K, V> e : bucket) {
                int idx = indexFor(e.key, buckets.length);
                if (buckets[idx] == null) buckets[idx] = new LinkedList<>();
                buckets[idx].add(e);
            }
        }
    }

    public static void main(String[] args) {
        HashTable<String, Integer> map = new HashTable<>();
        map.put("apple", 1);
        map.put("banana", 2);
        map.put("cherry", 3);
        map.put("apple", 10); // update
        System.out.println("get(apple): " + map.get("apple"));
        System.out.println("get(banana): " + map.get("banana"));
        System.out.println("get(missing): " + map.get("missing"));
        System.out.println("size: " + map.size());
        System.out.println("remove(banana): " + map.remove("banana"));
        System.out.println("get(banana) after remove: " + map.get("banana"));
        System.out.println("size: " + map.size());

        // force a resize past load factor
        for (int i = 0; i < 20; i++) map.put("k" + i, i);
        System.out.println("after 20 inserts, size: " + map.size() + ", get(k15): " + map.get("k15"));
    }
}
