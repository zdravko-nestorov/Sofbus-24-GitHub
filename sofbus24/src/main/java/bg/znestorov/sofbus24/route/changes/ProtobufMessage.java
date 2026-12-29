package bg.znestorov.sofbus24.route.changes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One message in the format Protocol Buffers. It is a list of fields, and each one has a number
 * and a value: a whole number, or bytes with a text or with another message
 *
 * @author Zdravko Nestorov
 * @version 1.0
 */
class ProtobufMessage {

    private final byte[] data;
    private final Map<Integer, List<Object>> fields = new HashMap<>();
    private int position;

    /**
     * Read all fields of the message
     *
     * @param data the bytes of the message
     * @throws IOException if the bytes are not a whole message
     */
    ProtobufMessage(byte[] data) throws IOException {
        this.data = data;

        while (position < data.length) {
            long key = readNumber();
            Object value;

            switch ((int) (key & 7)) {
                case 0:
                    value = readNumber();
                    break;
                case 1:
                    value = readBytes(8);
                    break;
                case 2:
                    value = readBytes(readNumber());
                    break;
                case 5:
                    value = readBytes(4);
                    break;
                default:
                    throw new IOException("Unknown type of a field");
            }

            int field = (int) (key >>> 3);
            if (!fields.containsKey(field)) {
                fields.put(field, new ArrayList<>());
            }
            fields.get(field).add(value);
        }
    }

    private long readNumber() throws IOException {
        long number = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            byte part = readBytes(1)[0];
            number |= (long) (part & 0x7F) << shift;
            if (part >= 0) {
                return number;
            }
        }
        throw new IOException("The number is too long");
    }

    private byte[] readBytes(long length) throws IOException {
        if (length < 0 || length > data.length - position) {
            throw new IOException("The message is cut");
        }
        byte[] bytes = new byte[(int) length];
        System.arraycopy(data, position, bytes, 0, bytes.length);
        position += bytes.length;
        return bytes;
    }

    /**
     * Get the messages in a field
     *
     * @param field the number of the field
     * @return the messages (an empty list if there is no such field)
     */
    List<ProtobufMessage> getMessages(int field) throws IOException {
        List<ProtobufMessage> messages = new ArrayList<>();
        for (Object value : getValues(field)) {
            if (value instanceof byte[]) {
                messages.add(new ProtobufMessage((byte[]) value));
            }
        }
        return messages;
    }

    /**
     * Get the text in a field
     *
     * @param field the number of the field
     * @return the text (an empty text if there is no such field)
     */
    String getText(int field) {
        List<Object> values = getValues(field);
        return !values.isEmpty() && values.get(0) instanceof byte[]
                ? new String((byte[]) values.get(0), StandardCharsets.UTF_8) : "";
    }

    /**
     * Get the whole number in a field
     *
     * @param field the number of the field
     * @return the number (zero if there is no such field)
     */
    long getNumber(int field) {
        List<Object> values = getValues(field);
        return !values.isEmpty() && values.get(0) instanceof Long ? (Long) values.get(0) : 0;
    }

    private List<Object> getValues(int field) {
        List<Object> values = fields.get(field);
        return values == null ? new ArrayList<>() : values;
    }
}
