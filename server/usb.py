from subprocess import run

from waybills import DATA, PORT, create_server

PACKAGE = "ru.mat0kz.waybill"


def adb(*args, data=None):
    run(["adb", *args], input=data, check=True)


if __name__ == "__main__":
    with create_server(DATA) as server:
        port = f"tcp:{PORT}"
        adb("reverse", port, port)
        try:
            adb("shell", "-T", "run-as", PACKAGE, "mkdir", "-p", "files")
            adb("shell", "-T", "run-as", PACKAGE, "dd", "of=files/server.key.tmp",
                data=(DATA / "key.txt").read_bytes())
            adb("shell", "run-as", PACKAGE, "mv", "files/server.key.tmp", "files/server.key")
            print(f"Waybill server on 127.0.0.1:{PORT}. Press Ctrl+C to stop.", flush=True)
            adb("shell", "am", "start", "-n", PACKAGE + "/.MainActivity")
            server.serve_forever()
        except KeyboardInterrupt:
            pass
        finally:
            adb("reverse", "--remove", port)
