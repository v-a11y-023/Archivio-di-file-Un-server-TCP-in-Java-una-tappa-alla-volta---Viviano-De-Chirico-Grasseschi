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
    private final PrintWriter out;

    public ClientHandler(Socket s) throws IOException {
        this.socket = s;
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

    }

    // metodo per punto 5 per non stare a stampare la risposta ogni volta

    private void inviaRisposta(int codice, String frase, String tipo, String contenuto) {
        // Calcola la lunghezza esatta in byte (fondamentale se ci sono lettere
        // accentate!)
        byte[] byteContenuto = contenuto.getBytes(StandardCharsets.UTF_8);

        out.println(codice + " " + frase);
        out.println("Content-Type: " + tipo);
        out.println("Content-Length: " + byteContenuto.length);
        out.println(); // Riga vuota che separa intestazioni e corpo
        out.print(contenuto);
        out.flush(); // Assicura che i dati vengano inviati subito
    }

    // Inizio punto 2

    @Override
    public void run() {
        // rimpiazzo con il punto 3
        String[][] AllowedExt = {
                { "txt", "text/plain; charset=utf-8" },
                { "md", "text/markdown; charset=utf-8" },
                { "csv", "text/csv; charset=utf-8" },
        };
        try (socket; in; out) {
            String richiesta = in.readLine();
            if (richiesta == null || richiesta.trim().isEmpty()) {
                return;
            }

            String[] parti = richiesta.trim().split("\\s+");
            stampaRichiesta(parti);

            if (parti.length > 3) {
                inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata");
                return;
            } else if (parti.length < 3) {
                inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata");
                return;
            }

            // Accetta solo lettere, numeri, _ e - seguiti da .txt (es. "prova.txt",
            // "doc_1.txt")
            else if (parti[1].contains(".") || parti[1].contains(" ") || !parti[1].startsWith("/")
                    || !parti[2].startsWith("ARCH/")) {
                inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata");
                return;
            } else if (!parti[2].endsWith("1.0")) {
                inviaRisposta(505, "Version Not Supported", "text/plain; charset=utf-8", "Versione non supportata");
                return;
            }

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
                    inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Intestazione non valida");
                    return;
                }

                String nome = riga.substring(0, duePunti).trim().toLowerCase();
                String valore = riga.substring(duePunti + 1).trim();

                headers.put(nome, valore);
            }

            String userAgent = headers.get("user-agent");
            String accept = headers.get("accept");
            if (accept != null) {
                accept = accept.toLowerCase();
            }

            if (userAgent != null && !userAgent.isEmpty()) {
                System.out.println("User-Agent: " + userAgent);
            }

            if (parti[0].equals("LEGGI")) {
                if (parti[1] == null || parti[1].equals("LEGGI")) {
                    inviaRisposta(400, "Bad Request", "text/plain; charset=utf-8", "Richiesta non supportata");
                    return;
                }

                String nomeFile = parti[1].substring(1);
                File cartella = new File("collaborazione/src/documenti");

                if (accept != null) {
                    accept = accept.toLowerCase();
                }

                if (accept == null || accept.isEmpty() || accept.contains("*/*")) {
                    int count = 0;
                    for (int i = 0; i < 3; i++) {
                        count = count + 1;
                        // adattato a richiesta della tappa 3
                        String NF = nomeFile + "." + AllowedExt[i][0];
                        System.out.println(NF);
                        File file = new File(cartella, NF);
                        System.out.println(file.getAbsolutePath());
                        boolean presente = file.isFile();
                        if (presente == true) {
                            try {
                                byte[] dati = Files.readAllBytes(file.toPath());
                                String contenuto = new String(dati, StandardCharsets.UTF_8);
                                count = 0;
                                // stampa per punto 4
                                inviaRisposta(200, "OK", AllowedExt[i][1], contenuto);
                                return;

                            } catch (IOException e) {
                                inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                        "Problema del sv");
                                return;
                            }

                        } else {
                            if (count == 3) {
                                inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                        "File \"" + parti[1] + "\" non trovato.");
                                count = 0;
                            }

                        }
                    }
                } else if (accept.contains("text/markdown")) {
                    String NF = nomeFile + "." + "md";
                    File file = new File(cartella, NF);
                    if (file.isFile()) {
                        try {
                            byte[] dati = Files.readAllBytes(file.toPath());
                            String contenuto = new String(dati, StandardCharsets.UTF_8);
                            inviaRisposta(200, "OK", "text/markdown; charset=utf-8", contenuto);
                        } catch (IOException e) {
                            inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                    "Problema del sv");
                        }
                    } else {
                        inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                "File \"" + parti[1] + "\" non trovato.");
                    }
                } else if (accept.contains("text/plain")) {
                    String NF = nomeFile + "." + "txt";
                    File file = new File(cartella, NF);
                    if (file.isFile()) {
                        try {
                            byte[] dati = Files.readAllBytes(file.toPath());
                            String contenuto = new String(dati, StandardCharsets.UTF_8);
                            inviaRisposta(200, "OK", "text/plain; charset=utf-8", contenuto);
                        } catch (IOException e) {
                            inviaRisposta(500, "Internal Server Error", "text/plain; charset=utf-8",
                                    "Problema del sv");
                        }
                    } else {
                        inviaRisposta(404, "Not Found", "text/plain; charset=utf-8",
                                "File \"" + parti[1] + "\" non trovato.");
                    }
                } else {
                    inviaRisposta(406, "Not Acceptable", "text/plain; charset=utf-8", "Formato non accettabile");
                    return;
                }

            } else {
                inviaRisposta(501, "Not Implemented", "text/plain; charset=utf-8",
                        "Comando \"" + parti[0] + "\" non supportato.");
            }

        } catch (IOException e) {
            System.err.println("Errore nella comunicazione con il client: " + e.getMessage());
        }

    }

    private void stampaRichiesta(String[] parti) {
        System.out.println("Messaggio ricevuto: " + java.util.Arrays.toString(parti));
    }
}
