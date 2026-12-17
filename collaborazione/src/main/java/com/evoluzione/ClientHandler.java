package com.evoluzione;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public class ClientHandler extends Thread {
    private final Socket socket;
    private final BufferedReader in;
    private final OutputStream rawOut; // MODIFICA 1: sostituisce PrintWriter

    public ClientHandler(Socket s) throws IOException {
        this.socket = s;
        this.socket.setSoTimeout(10000); // Timeout di 10 secondi per il keep-alive
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.rawOut = socket.getOutputStream(); // MODIFICA 1: inizializza OutputStream
    }

    // MODIFICA 2: invia header e corpo in byte esatti per evitare blocchi con curl
    private void inviaRisposta(int codice, String frase, String tipo, String contenuto, boolean keepAlive) {
        try {
            byte[] byteContenuto = contenuto.getBytes(StandardCharsets.UTF_8);
            String connessione = keepAlive ? "keep-alive" : "close";
            //punto 7 e 8
            String headers = "HTTP/1.0 " + codice + " " + frase + "\r\n" +
                    "Content-Type: " + tipo + "\r\n" +
                    "Content-Length: " + byteContenuto.length + "\r\n" +
                    "Connection: " + connessione + "\r\n" +
                    (keepAlive ? "Keep-Alive: timeout=10\r\n" : "") +
                    "\r\n";

            rawOut.write(headers.getBytes(StandardCharsets.UTF_8));
            rawOut.write(byteContenuto);
            rawOut.flush();
        } catch (IOException e) {
            System.err.println("Errore nell'invio della risposta: " + e.getMessage());
        }
    }
    //breakdown risposta come chiesto da p.9
    private boolean risorsaValida(String risorsa) {
        if (risorsa == null || !risorsa.startsWith("/")) {
            return false;
        }
        String[] segmenti = risorsa.split("/", -1);
        for (int i = 1; i < segmenti.length; i++) {
            if (segmenti[i].isEmpty() || segmenti[i].contains(".") || segmenti[i].contains("\\")) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void run() {
        // MODIFICA 3: rimosso "csv", supportati solo txt e md
        String[][] AllowedExt = {
                { "txt", "text/plain; charset=utf-8" },
                { "md", "text/markdown; charset=utf-8" },
        };

        // MODIFICA: usa rawOut al posto di out nel try-with-resources
        try (socket; in; rawOut) {
            boolean continuaConnessione = true;

            while (continuaConnessione) {
                String richiesta;
                try {
                    richiesta = in.readLine();
                } catch (SocketTimeoutException e) {
                    break;
                }

                if (richiesta == null) {
                    break;
                }
                if (richiesta.trim().isEmpty()) {
                    continue;
                }

                String[] parti = richiesta.trim().split("\\s+");
                stampaRichiesta(parti);

                if (parti.length > 3 || parti.length < 3) {
                    inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata", false);
                    break;
                } else if (!risorsaValida(parti[1]) || parti[1].contains(" ") || (!parti[2].startsWith("HTTP/"))) {
                    inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata", false);
                    break;
                } else if (!parti[2].equals("HTTP/1.0") && !parti[2].equals("HTTP/1.1")) {
                    inviaRisposta(505, "Version Not Supported", "text/plain; charset=utf-8", "Versione non supportata",
                            false);
                    break;
                }
                //hashmap richiesta dal punto 6
                Map<String, String> headers = new HashMap<>();
                String riga;

                while (true) {
                    riga = in.readLine();

                    if (riga == null) {
                        return;
                    }

                    if (riga.isEmpty()) {
                        break;
                    }

                    int duePunti = riga.indexOf(':');
                    if (duePunti <= 0) {
                        inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Intestazione non valida",
                                false);
                        return;
                    }

                    String nome = riga.substring(0, duePunti).trim().toLowerCase();
                    String valore = riga.substring(duePunti + 1).trim();

                    headers.put(nome, valore);
                }
                //connessioni basate su HTTP 1.1 per la gestione della chiusura
                String connectionHeader = headers.get("connection");
                if (parti[2].equals("HTTP/1.1")) {
                    continuaConnessione = (connectionHeader == null || !connectionHeader.equalsIgnoreCase("close"));
                } else {
                    continuaConnessione = (connectionHeader != null && connectionHeader.equalsIgnoreCase("keep-alive"));
                }

                String userAgent = headers.get("user-agent");
                String accept = headers.get("accept");
                if (accept != null) {
                    accept = accept.toLowerCase();
                }
        //useragent funziona in ogni caso quando non speicificato
                if (userAgent != null && !userAgent.isEmpty()) {
                    System.out.println("User-Agent: " + userAgent);
                }

                if (parti[0].equals("LEGGI") || parti[0].equals("GET")) {
                    if (parti[1] == null || parti[1].equals("LEGGI")) {
                        inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata",
                                false);
                        break;
                    }

                    String nomeFile = parti[1].substring(1);
                    File cartella = new File("collaborazione/src/documenti");

                    if (accept == null || accept.isEmpty() || accept.contains("*/*")) {
                        int count = 0;
                        // MODIFICA 3b: ciclo legato a AllowedExt.length (ora 2 invece di 3)
                        for (int i = 0; i < AllowedExt.length; i++) {
                            count = count + 1;
                            String NF = nomeFile + "." + AllowedExt[i][0];
                            System.out.println(NF);
                            File file = new File(cartella, NF);
                            System.out.println(file.getAbsolutePath());
                            boolean presente = file.isFile();
                            if (presente) {
                                try {
                                    byte[] dati = Files.readAllBytes(file.toPath());
                                    String contenuto = new String(dati, StandardCharsets.UTF_8);
                                    count = 0;
                                    inviaRisposta(200, "OK", AllowedExt[i][1], contenuto, continuaConnessione);
                                    break;

                                } catch (IOException e) {
                                    inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                            "Problema del sv", false);
                                    return;
                                }

                            } else {
                                if (count == AllowedExt.length) {
                                    inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                            "File \"" + parti[1] + "\" non trovato.", continuaConnessione);
                                    count = 0;
                                }
                            }
                        }
                    } else if (accept.contains("text/markdown")) {
                        String NF = nomeFile + ".md";
                        File file = new File(cartella, NF);
                        if (file.isFile()) {
                            try {
                                byte[] dati = Files.readAllBytes(file.toPath());
                                String contenuto = new String(dati, StandardCharsets.UTF_8);
                                inviaRisposta(200, "OK", "text/markdown; charset=utf-8", contenuto,
                                        continuaConnessione);
                            } catch (IOException e) {
                                inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                        "Problema del sv", false);
                                return;
                            }
                        } else {
                            inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                    "File \"" + parti[1] + "\" non trovato.", continuaConnessione);
                        }
                    } else if (accept.contains("text/plain")) {
                        String NF = nomeFile + ".txt";
                        File file = new File(cartella, NF);
                        if (file.isFile()) {
                            try {
                                byte[] dati = Files.readAllBytes(file.toPath());
                                String contenuto = new String(dati, StandardCharsets.UTF_8);
                                inviaRisposta(200, "OK", "text/plain; charset=utf-8", contenuto, continuaConnessione);
                            } catch (IOException e) {
                                inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                        "Problema del sv", false);
                                return;
                            }
                        } else {
                            inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                    "File \"" + parti[1] + "\" non trovato.", continuaConnessione);
                        }
                    } else {
                        inviaRisposta(406, "Not Acceptable", "text/plain; charset=utf-8", "Formato non accettabile",
                                continuaConnessione);
                    }
                } else {
                    inviaRisposta(501, "Not Implemented", "text/plain; charset=utf-8",
                            "Comando " + parti[0] + " non supportato.", continuaConnessione);
                }
            }
        } catch (IOException e) {
            System.err.println("Errore nella comunicazione con il client: " + e.getMessage());
        }
    }

    private void stampaRichiesta(String[] parti) {
        System.out.println("Messaggio ricevuto: " + java.util.Arrays.toString(parti));
    }
}
