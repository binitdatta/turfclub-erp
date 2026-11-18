"""Flask-WTF forms. Every POST carries a CSRF token; the approver's edit fields are dynamic per action and are read
from the same request after the form validates."""
from __future__ import annotations

from flask_wtf import FlaskForm
from wtforms import HiddenField, StringField, TextAreaField
from wtforms.validators import AnyOf, DataRequired, Length, Optional


class DecisionForm(FlaskForm):
    # filled by the Approve / Reject button that was pressed (<button name="decision" value="APPROVE">)
    decision = HiddenField(validators=[DataRequired(), AnyOf(["APPROVE", "REJECT"])])
    comment = TextAreaField("Comment", validators=[Optional(), Length(max=1000)])


class ActionForm(FlaskForm):
    """A bare POST with CSRF protection: run now, switch on / off."""
    note = StringField(validators=[Optional(), Length(max=200)])
