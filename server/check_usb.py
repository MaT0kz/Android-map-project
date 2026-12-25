from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
from threading import Thread

from waybills import create_server


def adb(*args):
    run(["adb", *args], check=True)


if __name__ == "__main__":
    with TemporaryDirectory() as folder, create_server(Path(folder), 18708) as server:
        adb("reverse", "tcp:18708", "tcp:18708")
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            adb("shell", "am", "instrument", "-w", "-e", "class", "ru.mat0kz.waybill.UsbSyncTest",
                "-e", "testServerKey", (Path(folder) / "key.txt").read_text(),
                "ru.mat0kz.waybill.test/androidx.test.runner.AndroidJUnitRunner")
        finally:
            server.shutdown()
            adb("reverse", "--remove", "tcp:18708")
