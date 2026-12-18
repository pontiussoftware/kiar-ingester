import {AfterViewInit, Component, inject} from "@angular/core";
import {TranslatePipe, TranslateService} from "@ngx-translate/core";
import {AbstractControl, FormControl, FormGroup, FormsModule, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators} from "@angular/forms";
import {SessionService, SessionStatus, User} from "../../../../../openapi";
import {Observer} from "rxjs";
import {MatSnackBar, MatSnackBarConfig} from "@angular/material/snack-bar";
import {PASSWORD_MIN_LENGTH} from "../../../utilities/password";
import {MatDialogActions, MatDialogContent, MatDialogTitle} from "@angular/material/dialog";
import {MatError, MatFormField, MatInput, MatLabel} from "@angular/material/input";
import {MatButton} from "@angular/material/button";

/** A new password is optional; if one is entered, it must have the minimum length. */
const NEW_PASSWORD_VALIDATOR: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const value = control.value ?? ''
  return value.length > 0 && value.length < PASSWORD_MIN_LENGTH ? { minlength: true } : null
}

/** The repeated password must be the same as the new password. */
const REPEATED_PASSWORD_VALIDATOR: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const first = control.parent?.get('passwordFirst')?.value ?? ''
  return (control.value ?? '') === first ? null : { notSame: true }
}

/** The current password is only required when a new password has been entered. */
const CURRENT_PASSWORD_VALIDATOR: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const first = control.parent?.get('password')?.get('passwordFirst')?.value ?? ''
  return first.length > 0 && (control.value ?? '').length === 0 ? { required: true } : null
}

@Component({
    selector: 'app-user-profile',
    templateUrl: './profile.component.html',
    styleUrls: ['./profile.component.scss'],
    imports: [MatDialogTitle, MatDialogContent, FormsModule, ReactiveFormsModule, MatFormField, MatLabel, MatInput, MatError, MatDialogActions, MatButton, TranslatePipe]
})
export class ProfileComponent implements AfterViewInit {
  /** The {@link SessionService} used to access the current session. */
  private service = inject(SessionService);

  /** The {@link MatSnackBar} used to display notifications. */
  private snackBar = inject(MatSnackBar);

  /** The {@link TranslateService} used to resolve user-facing messages. */
  private translate = inject(TranslateService);

  /** The {@link FormGroup} that backs this {@link ProfileComponent}. Username, role and institution are shown but cannot be edited. */
  public formControl: FormGroup = new FormGroup({
    username: new FormControl({value: '', disabled: true}),
    email: new FormControl('', [Validators.email]),
    role: new FormControl({value: '', disabled: true}),
    institution: new FormControl({value: '', disabled: true}),
    currentPassword: new FormControl('', [CURRENT_PASSWORD_VALIDATOR]),
    password: new FormGroup({
      passwordFirst: new FormControl('', [NEW_PASSWORD_VALIDATOR]),
      passwordSecond: new FormControl('', [REPEATED_PASSWORD_VALIDATOR])
    })
  })

  /** The {@link User} as last loaded from the server. */
  private user: User | null = null

  constructor() {
    /* The repeated and the current password are validated against the new password, so they are checked again whenever it changes. */
    this.formControl.get('password')?.get('passwordFirst')?.valueChanges.subscribe(() => {
      this.formControl.get('password')?.get('passwordSecond')?.updateValueAndValidity()
      this.formControl.get('currentPassword')?.updateValueAndValidity()
    })
  }

  ngAfterViewInit() {
    this.reload()
  }

  /**
   * Reloads the user data that backs this form and clears the password fields.
   */
  public reload() {
    this.service.getUser().subscribe(u => {
      this.user = u
      this.formControl.reset({
        username: u.username,
        email: u.email ?? '',
        role: u.role,
        institution: u.institution?.displayName ?? u.institution?.name ?? '',
        currentPassword: '',
        password: { passwordFirst: '', passwordSecond: '' }
      })
    })
  }

  /**
   * Submits update user data to the server.
   */
  public update() {
    if (!this.user) return
    if (this.formControl.invalid) {
      this.formControl.markAllAsTouched() /* Shows the error of every field that needs attention. */
      return
    }

    const observer: Partial<Observer<SessionStatus>> = {
      next: () => {
        this.snackBar.open(this.translate.instant('profile.messages.updated'), this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig)
        this.reload()
      },
      error: (err: any) => {
        this.snackBar.open(this.translate.instant('profile.messages.updateFailed', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), { duration: 5000 } as MatSnackBarConfig)
      }
    }

    /* The server expects the complete user object; only e-mail and passwords are taken from the form. A password is only sent if a new one was entered. */
    const password: string = this.formControl.get('password')?.get('passwordFirst')?.value ?? ''
    const email: string = this.formControl.get('email')?.value ?? ''
    this.service.putUpdateCurrentUser({
      ...this.user,
      email: email.length > 0 ? email : undefined,
      password: password.length > 0 ? password : undefined,
      currentPassword: password.length > 0 ? this.formControl.get('currentPassword')?.value : undefined
    }).subscribe(observer)
  }
}
