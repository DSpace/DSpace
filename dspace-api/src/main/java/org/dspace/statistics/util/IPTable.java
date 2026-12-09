/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.statistics.util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A Spare v4 IPTable implementation that uses nested HashMaps
 * to optimize IP address matching over ranges of IP addresses.
 *
 * @author mdiggory at atmire.com
 */
public class IPTable {
    private static final Logger log = LogManager.getLogger(IPTable.class);

    /* Regular expression matching any octet (0 to 255) of a dotted-quad address, as used by toRegex() */
    private static final String ANY_OCTET = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";

    /* A lookup tree for IP addresses and SubnetRanges */
    private final Set<IPRange> ipRanges = new HashSet<>();

    /**
     * Internal class representing an IP range
     */
    static class IPRange {

        /* Lowest address in the range */
        private final long ipLo;

        /* Highest address in the range */
        private final long ipHi;

        IPRange(long ipLo, long ipHi) {
            this.ipLo = ipLo;
            this.ipHi = ipHi;
        }

        /**
         * Get the lowest address in the range
         * @return  the lowest address as a long integer
         */
        public long getIpLo() {
            return ipLo;
        }

        /**
         * Get the highest address in the range
         * @return  the highest address as a long integer
         */
        public long getIpHi() {
            return ipHi;
        }
    }

    /**
     * Can be full v4 IP, subnet or range string.
     * <ul>
     *   <li>A full address is a complete dotted-quad:  {@code "1.2.3.4".}
     *   <li>A subnet is a dotted-triplet:  {@code "1.2.3"}.  It means an entire
     *       Class C subnet:  "1.2.3.0-1.2.3.255".
     *   <li>A range is two dotted-quad addresses separated by hyphen:
     *       {@code "1.2.3.4-1.2.3.14"}.  Only the final octet may be different.
     *   <li>A CIDR block:  {@code "172.16.0.0/12"}.
     * </ul>
     *
     * Only IPv4 is supported: an IPv6 address is ignored (and a warning logged).
     *
     * @param ip IP address(es)
     * @throws IPFormatException Exception Class to deal with IPFormat errors.
     */
    public void add(String ip) throws IPFormatException {

        // ipToLong() keeps just the last 64 bits of an IPv6 address, which would then be read as an IPv4 range
        if (ip.contains(":")) {
            log.warn("Ignoring {}: only IPv4 addresses are supported", ip);
            return;
        }

        String start;

        String end;

        String[] range = ip.split("-");

        if (range.length == 2) {

            start = range[0].trim();
            end = range[1].trim();

            try {
                long ipLo = ipToLong(InetAddress.getByName(start));
                long ipHi = ipToLong(InetAddress.getByName(end));
                ipRanges.add(new IPRange(ipLo, ipHi));
                return;
            } catch (UnknownHostException e) {
                throw new IPFormatException(ip + " - Range format should be similar to 1.2.3.0-1.2.3.255");
            }

        } else {
            // Convert implicit ranges to netmask format
            //  192       -> 192.0.0.0/8
            //  192.168   -> 192.168.0.0/16
            //  192.168.1 -> 192.168.1.0/24
            int periods = StringUtils.countMatches(ip, '.');
            if (periods < 3) {
                ip = StringUtils.join(ip, StringUtils.repeat(".0", 4 - periods - 1), "/", (periods + 1) * 8);
            }

            if (ip.contains("/")) {
                String[] parts = ip.split("/");
                try {
                    long ipLong = ipToLong(InetAddress.getByName(parts[0]));
                    long mask = (long) Math.pow(2, 32 - Integer.parseInt(parts[1]));
                    long ipLo = (ipLong / mask) * mask;
                    long ipHi = (( (ipLong / mask) + 1) * mask) - 1;
                    ipRanges.add(new IPRange(ipLo, ipHi));
                    return;
                } catch (Exception e) {
                    throw new IPFormatException(ip + " - Range format should be similar to 172.16.0.0/12");
                }
            } else {
                try {
                    long ipLo = ipToLong(InetAddress.getByName(ip));
                    ipRanges.add(new IPRange(ipLo, ipLo));
                    return;
                } catch (UnknownHostException e) {
                    throw new IPFormatException(ip + " - IP address format should be similar to 1.2.3.14");
                }
            }
        }
    }

    /**
     * Convert an IP address to a long integer
     * @param ip    the IP address
     * @return
     */
    public static long ipToLong(InetAddress ip) {
        byte[] octets = ip.getAddress();
        long result = 0;
        for (byte octet : octets) {
            result <<= 8;
            result |= octet & 0xff;
        }
        return result;
    }

    /**
     * Convert a long integer into an IP address string
     * @param ip    the IP address as a long integer
     * @return
     */
    public static String longToIp(long ip) {
        long part = ip;
        String[] parts = new String[4];
        for (int i = 0; i < 4; i++) {
            long octet = part & 0xff;
            parts[3 - i] = String.valueOf(octet);
            part = part / 256;
        }

        return parts[0] + "." + parts[1] + "." + parts[2] + "." + parts[3];
    }

    /**
     * Check whether a given address is contained in this netblock.
     *
     * @param ip the address to be tested
     * @return true if {@code ip} is within this table's limits.  Returns false
     *         if {@code ip} looks like an IPv6 address.
     * @throws IPFormatException Exception Class to deal with IPFormat errors.
     */
    public boolean contains(String ip) throws IPFormatException {
        if (null == ip) {
            throw new IPFormatException("Address may not be null");
        }

        try {
            InetAddress address = InetAddress.getByName(ip);
            // Only IPv4 is supported: ipToLong() keeps just the last 64 bits of an IPv6 address, which could
            // then fall within an IPv4 range
            if (!(address instanceof Inet4Address)) {
                return false;
            }
            long ipToTest = ipToLong(address);
            return ipRanges.stream()
                    .anyMatch(ipRange -> (ipToTest >= ipRange.getIpLo() && ipToTest <= ipRange.getIpHi()));
        } catch (UnknownHostException e) {
            throw new IPFormatException("ip not valid");
        }
    }

    /**
     * Convert to a Set. This set contains all IPs in the range
     *
     * @return this table's content as a Set
     */
    public Set<String> toSet() {
        HashSet<String> set = new HashSet<>();

        Iterator<IPRange> ipRangeIterator = ipRanges.iterator();
        while (ipRangeIterator.hasNext()) {
            IPRange ipRange = ipRangeIterator.next();
            long ipLo = ipRange.getIpLo();
            long ipHi = ipRange.getIpHi();
            for (long ip = ipLo; ip <= ipHi; ip++) {
                set.add(longToIp(ip));
            }
        }

        return set;
    }

    /**
     * Represent this IP table as a regular expression, for components that are configured with a pattern of
     * addresses. The expression matches the canonical dotted-quad form of an IPv4 address exactly when
     * {@link #contains(String)} is true for it.
     *
     * @return the regular expression, or null if the table contains no IPv4 address
     */
    public String toRegex() {
        List<String> patterns = new ArrayList<>();
        for (IPRange ipRange : ipRanges) {
            // contains() only ever tests IPv4 addresses, i.e. values from 0 to 2^32 - 1
            long ip = Math.max(ipRange.getIpLo(), 0L);
            long ipHi = Math.min(ipRange.getIpHi(), 0xFFFFFFFFL);
            // Split the range into the largest CIDR blocks that fit in it
            while (ip <= ipHi) {
                int hostBits = Long.numberOfTrailingZeros(ip | (1L << 32));
                while (ip + (1L << hostBits) - 1 > ipHi) {
                    hostBits--;
                }
                patterns.add(cidrToRegex(ip, 32 - hostBits));
                ip += 1L << hostBits;
            }
        }
        return patterns.isEmpty() ? null : String.join("|", patterns);
    }

    /**
     * Regular expression matching the dotted-quad form of every address in a CIDR block.
     *
     * @param ip           the first address of the block
     * @param prefixLength the number of leading bits shared by every address of the block
     * @return the regular expression
     */
    private static String cidrToRegex(long ip, int prefixLength) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            int octet = (int) ((ip >> (24 - 8 * i)) & 0xFF);
            int fixedBits = Math.max(0, Math.min(8, prefixLength - 8 * i));
            if (i > 0) {
                regex.append("\\.");
            }
            if (fixedBits == 8) {
                regex.append(octet);
            } else if (fixedBits == 0) {
                regex.append(ANY_OCTET);
            } else {
                // Only some bits of this octet are fixed: list every value it can take
                StringJoiner values = new StringJoiner("|", "(?:", ")");
                for (int value = octet; value < octet + (1 << (8 - fixedBits)); value++) {
                    values.add(String.valueOf(value));
                }
                regex.append(values);
            }
        }
        return regex.toString();
    }

    /**
     * Return whether IPTable is empty (having no entries)
     * @return true if empty, false otherwise
     */
    public boolean isEmpty() {
        return ipRanges.isEmpty();
    }

    /**
     * Exception Class to deal with IPFormat errors.
     */
    public static class IPFormatException extends Exception {
        public IPFormatException(String s) {
            super(s);
        }
    }

    /**
     * Represent this IP table as a string
     * @return  a string containing all IP ranges in this IP table
     */
    @Override
    public String toString() {
        StringBuilder stringBuilder = new StringBuilder();
        Iterator<IPRange> ipRangeIterator = ipRanges.iterator();
        while (ipRangeIterator.hasNext()) {
            IPRange ipRange = ipRangeIterator.next();
            stringBuilder.append(longToIp(ipRange.getIpLo()))
                    .append("-")
                    .append(longToIp(ipRange.getIpHi()));
            if (ipRangeIterator.hasNext()) {
                stringBuilder.append(", ");
            }
        }
        return stringBuilder.toString();
    }
}
