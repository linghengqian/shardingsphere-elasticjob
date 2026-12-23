/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shardingsphere.elasticjob.test.natived.commons.audit;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Minimal SMTP server which accepts every message after the authentication with AUTH LOGIN or AUTH PLAIN, and keeps what it received.
 */
public final class FakeSmtpServer implements AutoCloseable {
    
    private final ServerSocket serverSocket;
    
    private final List<String> credentials = new CopyOnWriteArrayList<>();
    
    private final List<String> recipients = new CopyOnWriteArrayList<>();
    
    private final List<String> messages = new CopyOnWriteArrayList<>();
    
    public FakeSmtpServer() throws IOException {
        serverSocket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread thread = new Thread(this::acceptConnections, "fake-smtp-server");
        thread.setDaemon(true);
        thread.start();
    }
    
    /**
     * Get the port the server listens on.
     *
     * @return port
     */
    public int getPort() {
        return serverSocket.getLocalPort();
    }
    
    /**
     * Get the credentials the clients authenticated with, as <code>user:password</code>.
     *
     * @return credentials
     */
    public List<String> getCredentials() {
        return credentials;
    }
    
    /**
     * Get the recipients of the accepted messages.
     *
     * @return recipients
     */
    public List<String> getRecipients() {
        return recipients;
    }
    
    /**
     * Get the accepted messages, headers and body as they were sent.
     *
     * @return messages
     */
    public List<String> getMessages() {
        return messages;
    }
    
    private void acceptConnections() {
        while (!serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                Thread thread = new Thread(() -> serve(socket), "fake-smtp-connection");
                thread.setDaemon(true);
                thread.start();
            } catch (final IOException ignored) {
                return;
            }
        }
    }
    
    private void serve(final Socket socket) {
        try (Socket each = socket;
             BufferedReader reader = new BufferedReader(new InputStreamReader(each.getInputStream(), StandardCharsets.ISO_8859_1));
             Writer writer = new OutputStreamWriter(each.getOutputStream(), StandardCharsets.ISO_8859_1)) {
            reply(writer, "220 localhost fake smtp server");
            String line = reader.readLine();
            while (null != line) {
                String command = line.toUpperCase(Locale.ROOT);
                if (command.startsWith("EHLO")) {
                    reply(writer, "250-localhost");
                    reply(writer, "250-AUTH LOGIN PLAIN");
                    reply(writer, "250 8BITMIME");
                } else if (command.startsWith("AUTH LOGIN")) {
                    authenticateWithLogin(reader, writer, line);
                } else if (command.startsWith("AUTH PLAIN")) {
                    authenticateWithPlain(reader, writer, line);
                } else if (command.startsWith("RCPT TO:")) {
                    recipients.add(line.substring("RCPT TO:".length()).trim());
                    reply(writer, "250 ok");
                } else if ("DATA".equals(command)) {
                    reply(writer, "354 end the data with <CR><LF>.<CR><LF>");
                    receiveMessage(reader);
                    reply(writer, "250 queued");
                } else if (command.startsWith("QUIT")) {
                    reply(writer, "221 bye");
                    return;
                } else if (command.startsWith("HELO") || command.startsWith("MAIL FROM:") || command.startsWith("RSET") || command.startsWith("NOOP")) {
                    reply(writer, "250 ok");
                } else {
                    reply(writer, "502 command not implemented");
                }
                line = reader.readLine();
            }
        } catch (final IOException ignored) {
        }
    }
    
    private void authenticateWithLogin(final BufferedReader reader, final Writer writer, final String line) throws IOException {
        String[] parts = line.trim().split(" ");
        String user;
        if (3 == parts.length) {
            user = decode(parts[2]);
        } else {
            reply(writer, "334 " + encode("Username:"));
            user = decode(reader.readLine());
        }
        reply(writer, "334 " + encode("Password:"));
        String password = decode(reader.readLine());
        credentials.add(user + ":" + password);
        reply(writer, "235 authentication successful");
    }
    
    private void authenticateWithPlain(final BufferedReader reader, final Writer writer, final String line) throws IOException {
        String[] parts = line.trim().split(" ");
        String response;
        if (3 == parts.length) {
            response = decode(parts[2]);
        } else {
            reply(writer, "334 ");
            response = decode(reader.readLine());
        }
        String[] fields = response.split("\u0000", -1);
        credentials.add(fields[fields.length - 2] + ":" + fields[fields.length - 1]);
        reply(writer, "235 authentication successful");
    }
    
    private void receiveMessage(final BufferedReader reader) throws IOException {
        StringBuilder result = new StringBuilder();
        String line = reader.readLine();
        while (null != line && !".".equals(line)) {
            result.append(line).append('\n');
            line = reader.readLine();
        }
        messages.add(result.toString());
    }
    
    private void reply(final Writer writer, final String line) throws IOException {
        writer.write(line + "\r\n");
        writer.flush();
    }
    
    private String encode(final String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    
    private String decode(final String value) {
        return new String(Base64.getDecoder().decode(value.trim()), StandardCharsets.UTF_8);
    }
    
    @Override
    public void close() throws IOException {
        serverSocket.close();
    }
}
