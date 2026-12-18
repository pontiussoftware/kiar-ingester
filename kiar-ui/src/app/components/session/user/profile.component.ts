import {AfterViewInit, Component, inject} from "@angular/core";
import {TranslatePipe, TranslateService} from "@ngx-translate/core";
import {FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators} from "@angular/forms";
import {SessionService, SessionStatus, User} from "../../../../../openapi";
import {Observer} from "rxjs";
import {MatSnackBar, MatSnackBarConfig} from "@angular/material/snack-bar";
import {PASSWORD_VALIDATOR} from "../../../utilities/password";
import {MatDialogActions, MatDialogContent, MatDialogTitle} from "@angular/material/dialog";
import {MatError, MatFormField, MatInput, MatLabel} from "@angular/material/input";
import {MatButton} from "@angular/material/button";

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

  /** The {@link FormControl} that backs this {@link AddJobTemplateDialogComponent}. */
  public formControl: FormGroup =  new FormGroup({
    id: new FormControl('', [Validators.required]),
    username: new FormControl({value: '', disabled: true}, [Validators.required, Validators.minLength(3)]),
    email: new FormControl('', [Validators.email]),
    role: new FormControl({value: '', disabled: true}, [Validators.required]),
    institution: new FormControl({value: '', disabled: true}, [Validators.required]),
    currentPassword: new FormControl('', [Validators.required]),
    password: new FormGroup({
      passwordFirst: new FormControl(''),
      passwordSecond: new FormControl('')
    },{ validators: PASSWORD_VALIDATOR })
  })

  /** The {@link User} as last loaded from the server. */
  private user: User | null = null

  ngAfterViewInit() {
    this.reload()
  }

  /**
   * Reloads the user data that backs this form.
   */
  public reload() {
    this.service.getUser().subscribe(u => {
      this.user = u
      this.formControl.get('id')?.setValue(u.id)
      this.formControl.get('username')?.setValue(u.username)
      this.formControl.get('email')?.setValue(u.email)
      this.formControl.get('role')?.setValue(u.role)
      this.formControl.get('institution')?.setValue(u.institution)
    })
  }

  /**
   * Submits update user data to the server.
   */
  public update() {
    if (this.formControl.valid && this.user) {
        const observer = {
          next: (value) => {
            this.snackBar.open(this.translate.instant('profile.messages.updated'), this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig)
            this.formControl.get('currentPassword')?.reset('')
          },
          error: (err) => {
            this.snackBar.open(this.translate.instant('profile.messages.updateFailed', {error: err?.error?.description}), this.translate.instant('common.action.dismiss'), { duration: 2000 } as MatSnackBarConfig)
          }
        } as Observer<SessionStatus>

        /* The server expects the complete user object; only e-mail and password are taken from the form. */
        this.service.putUpdateCurrentUser({
          ...this.user,
          email: this.formControl.get('email')?.value,
          password: this.formControl.get('password')?.get('passwordFirst')?.value,
          currentPassword: this.formControl.get('currentPassword')?.value
        }).subscribe(observer)
      }
    }
}