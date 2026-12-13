import unittest
from unittest.mock import patch

import lab


class LabCliTest(unittest.TestCase):
    @patch("lab.subprocess.run")
    def test_docker_cli_uses_argument_list_without_shell(self, run):
        lab.compose("exec", "-T", "keycloak", lab.KCADM, "get", "roles/USER", "-r", "lab", capture=True)

        run.assert_called_once_with(
            ["docker", "compose", "exec", "-T", "keycloak", lab.KCADM, "get", "roles/USER", "-r", "lab"],
            cwd=lab.ROOT,
            check=True,
            capture_output=True,
            text=True,
            shell=False,
        )

    @patch("lab.configure_keycloak")
    @patch("lab.compose")
    def test_start_reconciles_without_deleting_volumes(self, compose, configure):
        with patch("sys.argv", ["lab.py", "start"]):
            lab.main()

        self.assertEqual(compose.call_args_list[0].args, ("up", "-d", "keycloak"))
        self.assertEqual(compose.call_args_list[1].args, ("up", "-d", "--build", "--remove-orphans"))
        configure.assert_called_once_with()


if __name__ == "__main__":
    unittest.main()
