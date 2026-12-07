/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.statistics.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

import org.dspace.statistics.util.IPTable.IPFormatException;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Ignore;
import org.junit.Test;

/**
 *
 * @author mwood
 */
public class IPTableTest {
    private static final String LOCALHOST = "127.0.0.1";

    public IPTableTest() {
    }

    @BeforeClass
    public static void setUpClass() {
    }

    @AfterClass
    public static void tearDownClass() {
    }

    @Before
    public void setUp() {
    }

    @After
    public void tearDown() {
    }

    /**
     * Test of add method, of class IPTable.
     * @throws java.lang.Exception passed through.
     */
    @Test
    public void testAdd() throws Exception {
        IPTable instance = new IPTable();
        // Add IP address
        instance.add(LOCALHOST);
        // Add IP range (contains 256 addresses)
        instance.add("192.168.1");

        // Make sure it returns the addresses for all ranges
        Set<String> ipSet = instance.toSet();
        assertEquals(257, ipSet.size());
        assertTrue(ipSet.contains(LOCALHOST));
        assertTrue(ipSet.contains("192.168.1.0"));
        assertTrue(ipSet.contains("192.168.1.255"));
    }

    @Test
    public void testAddSameIPTwice() throws Exception {
        IPTable instance = new IPTable();
        // Add same IP twice
        instance.add(LOCALHOST);
        instance.add(LOCALHOST);
        // Verify it only exists once
        assertEquals(1, instance.toSet().size());

        instance = new IPTable();
        // Add IP range w/ 256 addresses & then add an IP from within that range
        instance.add("192.168.1");
        instance.add("192.168.1.1");
        // Verify only the range exists
        Set<String> ipSet = instance.toSet();
        assertEquals(256, ipSet.size());
        assertTrue(ipSet.contains("192.168.1.1"));

        instance = new IPTable();
        // Now, switch order. Add IP address, then add a range encompassing that IP
        instance.add("192.168.1.1");
        instance.add("192.168.1");
        // Verify only the range exists
        ipSet = instance.toSet();
        assertEquals(256, ipSet.size());
        assertTrue(ipSet.contains("192.168.1.1"));
    }

    /**
     * Test of contains method, of class IPTable.
     * @throws java.lang.Exception passed through.
     */
    @Test
    public void testContains()
            throws Exception {
        IPTable instance = new IPTable();
        instance.add(LOCALHOST);
        boolean contains;

        contains = instance.contains(LOCALHOST);
        assertTrue("Address that was add()ed should match", contains);

        contains = instance.contains("192.168.1.1");
        assertFalse("Address that was not add()ed should not match", contains);

        contains = instance.contains("fec0:0:0:1::2");
        assertFalse("IPv6 address should not match anything.", contains);

        // Now test contains() finds an IP within a range of IPs
        instance.add("192.168.1");
        contains = instance.contains("192.168.1.1");
        assertTrue("IP within an add()ed range should match", contains);
    }

    @Test
    public void testDashRangeContains() throws Exception {
        IPTable instance = new IPTable();
        instance.add("192.168.0.0 - 192.168.0.245");

        assertTrue("Range should contain lower limit", instance.contains("192.168.0.0"));
        assertTrue("Range should contain upper limit", instance.contains("192.168.0.245"));
        assertTrue("Range should contain value in between limits", instance.contains("192.168.0.123"));
        assertTrue("Range should contain value in between limits", instance.contains("192.168.0.234"));

        assertFalse("Range should not contain value below lower limit", instance.contains("192.167.255.255"));
        assertFalse("Range should not contain value above upper limit", instance.contains("192.168.0.246"));
    }

    @Test
    public void testSubnetRangeContains() throws Exception {
        IPTable instance = new IPTable();
        instance.add("192.168.0.0/30");  // translates to 192.168.0.0 - 192.168.0.3

        assertTrue("Range should contain lower limit", instance.contains("192.168.0.0"));
        assertTrue("Range should contain upper limit", instance.contains("192.168.0.3"));
        assertTrue("Range should contain values in between limits", instance.contains("192.168.0.1"));
        assertTrue("Range should contain values in between limits", instance.contains("192.168.0.2"));

        assertFalse("Range should not contain value below lower limit", instance.contains("192.167.255.255"));
        assertFalse("Range should not contain value above upper limit", instance.contains("192.168.0.4"));
    }

    @Test
    public void testImplicitRangeContains() throws Exception {
        IPTable instance = new IPTable();
        instance.add("192.168.1");

        assertTrue("Range should contain lower limit", instance.contains("192.168.1.0"));
        assertTrue("Range should contain upper limit", instance.contains("192.168.1.255"));
        assertTrue("Range should contain values in between limits", instance.contains("192.168.1.123"));
        assertTrue("Range should contain values in between limits", instance.contains("192.168.1.234"));

        assertFalse("Range should not contain value below lower limit", instance.contains("192.168.0.0"));
        assertFalse("Range should not contain value above upper limit", instance.contains("192.168.2.0"));
    }

    @Test
    public void testAddIPv6Ignored() throws Exception {
        IPTable instance = new IPTable();
        instance.add(LOCALHOST);
        // Only IPv4 is supported: these entries must not be read as IPv4 ranges (such as 1.0.0.0/8 or 5.0.0.0/8)
        instance.add("::1");
        instance.add("fd00::5");
        instance.add("2001:db8::1-2001:db8::ff");

        assertFalse("IPv6 entry should not add an IPv4 range", instance.contains("1.2.3.4"));
        assertFalse("IPv6 entry should not add an IPv4 range", instance.contains("5.6.7.8"));
        assertTrue("IPv4 entry should still be contained", instance.contains(LOCALHOST));
        assertEquals("Only the IPv4 entry should be in the table", "127\\.0\\.0\\.1", instance.toRegex());
    }

    @Test
    public void testIPv6NotContained() throws Exception {
        IPTable instance = new IPTable();
        instance.add(LOCALHOST);
        instance.add("172.23.0");

        // The last 32 bits of these IPv6 addresses are 127.0.0.1 and 172.23.0.5
        assertFalse("IPv6 address should not match an IPv4 address", instance.contains("2001:db8::7f00:1"));
        assertFalse("IPv6 address should not match an IPv4 range", instance.contains("2001:db8:0:0:0:0:ac17:5"));
        assertFalse("IPv6 loopback should not match", instance.contains("::1"));
        // An IPv4-mapped IPv6 address is the IPv4 address itself
        assertTrue("IPv4-mapped address should match", instance.contains("::ffff:127.0.0.1"));
    }

    /**
     * Test of toRegex method: the regex matches an IPv4 address exactly when the table contains it.
     * @throws java.lang.Exception passed through.
     */
    @Test
    public void testToRegex() throws Exception {
        IPTable instance = new IPTable();
        instance.add(LOCALHOST);
        instance.add("192.168.1");
        instance.add("172.16.0.0/12");
        instance.add("10.0.0.5-10.0.0.9");
        instance.add("10.1.255.250-10.2.0.5");
        Pattern pattern = Pattern.compile(instance.toRegex());

        String[] addresses = {
            "127.0.0.1", "127.0.0.2", "192.168.1.0", "192.168.1.255", "192.168.0.255", "192.168.2.0",
            "172.16.0.0", "172.31.255.255", "172.15.255.255", "172.32.0.0", "10.0.0.4", "10.0.0.5", "10.0.0.9",
            "10.0.0.10", "10.1.255.249", "10.1.255.250", "10.2.0.5", "10.2.0.6", "8.8.8.8"
        };
        for (String address : addresses) {
            assertEquals("Regex should match " + address + " exactly when the table contains it",
                         instance.contains(address), pattern.matcher(address).matches());
        }

        Random random = new Random(1);
        long[] prefixes = {0L, 10L << 24, 172L << 24};
        for (int i = 0; i < 30000; i++) {
            long prefix = prefixes[i % prefixes.length];
            long ip = prefix == 0L ? random.nextInt() & 0xFFFFFFFFL : prefix | (random.nextInt() & 0xFFFFFFL);
            String address = IPTable.longToIp(ip);
            assertEquals("Regex should match " + address + " exactly when the table contains it",
                         instance.contains(address), pattern.matcher(address).matches());
        }
    }

    @Test
    public void testToRegexOctetRange() throws Exception {
        IPTable instance = new IPTable();
        instance.add("10");
        Pattern pattern = Pattern.compile(instance.toRegex());

        assertTrue(pattern.matcher("10.0.0.0").matches());
        assertTrue(pattern.matcher("10.255.255.255").matches());
        assertTrue(pattern.matcher("10.199.249.9").matches());
        assertFalse("An octet above 255 is not an address", pattern.matcher("10.256.0.1").matches());
        assertFalse("An octet above 255 is not an address", pattern.matcher("10.999.1.1").matches());
        assertFalse("A leading zero is not a canonical address", pattern.matcher("10.01.0.1").matches());
    }

    @Test
    public void testToRegexEmpty() {
        assertNull("An empty table has no regex", new IPTable().toRegex());
    }

    /**
     * Test of isEmpty method, of class IPTable.
     * @throws java.lang.Exception passed through.
     */
    @Test
    public void testisEmpty() throws Exception {
        IPTable instance = new IPTable();
        assertTrue(instance.isEmpty());
        instance.add(LOCALHOST);
        assertFalse(instance.isEmpty());
    }

    /**
     * Test of contains method when presented with an invalid address.
     * @throws Exception passed through.
     */
    @Test(expected = IPFormatException.class)
    public void testContainsBadFormat()
            throws Exception {
        IPTable instance = new IPTable();
        instance.add(LOCALHOST);
        boolean contains;

        // This should throw an IPFormatException.
        contains = instance.contains("axolotl");
        assertFalse("Nonsense string should raise an exception.", contains);
    }

    /**
     * Test of toSet method, of class IPTable.
     */
    @Ignore
    @Test
    public void testToSet() {
    }
}
