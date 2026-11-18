"""Sends the letters the AI employees write. MAIL_MODE=log (default) records the letter and writes it to the log -
nothing leaves the machine, which is what a demo or a test needs. MAIL_MODE=smtp also e-mails it through SMTP_HOST."""
from __future__ import annotations

import logging
import smtplib
from email.message import EmailMessage

log = logging.getLogger(__name__)


class MailError(RuntimeError):
    pass


class Mailer:
    def __init__(self, cfg):
        self.cfg = cfg

    @property
    def channel(self) -> str:
        return "EMAIL" if self.cfg.MAIL_MODE == "smtp" and self.cfg.SMTP_HOST else "EMAIL (logged, not sent)"

    def send(self, recipient: str | None, subject: str, body: str) -> str:
        """Returns the channel used. Raises MailError if SMTP is configured and refuses the message."""
        if self.cfg.MAIL_MODE != "smtp" or not self.cfg.SMTP_HOST:
            log.info("MAIL (log mode) to=%s subject=%s\n%s", recipient or "-", subject, body)
            return self.channel
        if not recipient:
            raise MailError("The customer has no e-mail address in the party register.")
        msg = EmailMessage()
        msg["From"] = self.cfg.MAIL_FROM
        msg["To"] = recipient
        msg["Subject"] = subject
        msg.set_content(body)
        try:
            with smtplib.SMTP(self.cfg.SMTP_HOST, self.cfg.SMTP_PORT, timeout=self.cfg.HTTP_TIMEOUT) as smtp:
                if self.cfg.SMTP_STARTTLS:
                    smtp.starttls()
                if self.cfg.SMTP_USER:
                    smtp.login(self.cfg.SMTP_USER, self.cfg.SMTP_PASSWORD or "")
                smtp.send_message(msg)
        except (OSError, smtplib.SMTPException) as e:
            raise MailError(f"SMTP refused the letter: {e}") from e
        return self.channel
